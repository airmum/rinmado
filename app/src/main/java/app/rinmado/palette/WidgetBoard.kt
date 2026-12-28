package app.rinmado.palette

import androidx.core.content.edit

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.rinmado.palette.BoardGrid.Tile
import app.rinmado.palette.ui.theme.Space
import kotlin.math.roundToInt

private class PlacementPreferences(private val prefs: SharedPreferences) : BoardStore {
    override fun read(key: String): Any? = try {
        prefs.getString(key, null)
    } catch (_: ClassCastException) { prefs.all[key] }

    override fun write(current: String, previous: String): Boolean {
        val before = listOf(BoardViewModel.CURRENT, BoardViewModel.PREVIOUS).associateWith(::read)
        // The KTX edit helper returns Unit. The board must know whether storage succeeded.
        val transaction = prefs.edit()
        transaction.putString(BoardViewModel.PREVIOUS, previous)
        transaction.putString(BoardViewModel.CURRENT, current)
        if (transaction.commit()) return true
        // commit() may have replaced the in-process snapshot despite a disk failure.
        prefs.edit(commit = true) {
            before.forEach { (key, value) ->
                when (value) {
                    is String -> putString(key, value)
                    is Int -> putInt(key, value)
                    is Boolean -> putBoolean(key, value)
                    is Long -> putLong(key, value)
                    is Float -> putFloat(key, value)
                    is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                    else -> remove(key)
                }
            }
        }
        return false
    }
}

/** Java host boundary. The framework binding lifecycle is independent of Compose. */
internal interface WidgetHostBoard {
    val a: Activity
    val prefs: SharedPreferences
    val editing: Boolean
    val original: String?
    val data: BoardGrid?
    val gridWidth: Int
    val cell: Int
    fun columns(): Int
    fun dp(value: Int): Int
    fun gap(): Int
    fun width(t: Tile): Int
    fun height(t: Tile): Int
    fun warn(reason: String)
    fun add(key: String, width: Int, height: Int): Boolean
}

/** Only this activity-scoped adapter owns Views, activity results and the framework host. */
internal class WidgetBoard(override val a: PaletteActivity) : DefaultLifecycleObserver, WidgetHostBoard {
    override val prefs = a.prefs
    val model = ViewModelProvider(a, viewModelFactory {
        val storage = PlacementPreferences(prefs)
        initializer { BoardViewModel(storage) }
    })[BoardViewModel::class.java]
    val host = HostedWidgets(this)
    override val editing get() = model.state.value.editing
    val recovering get() = model.state.value.recovering
    override val original get() = model.original
    override val data get() = model.state.value.grid
    private val recovery = WidgetRecovery(a, prefs)
    private var saved = false
    private var interrupted = false
    private var damaged = false
    var conflict = false
        private set
    var generation by mutableIntStateOf(0)
        private set
    override var gridWidth = 0
    override var cell = 0
    override fun columns() = requireNotNull(data).columns
    override fun dp(value: Int) = (a.resources.displayMetrics.density * value).roundToInt()
    override fun gap() = dp(Space.xs.value.toInt())
    override fun width(t: Tile) = t.w() * cell - gap()
    override fun height(t: Tile) = t.h() * dp(requireNotNull(data).heightDp) - gap()
    override fun warn(reason: String) = model.warn(reason)
    override fun add(key: String, width: Int, height: Int) = model.add(key, width, height)

    private fun snapshot() = Bundle().apply {
        putBundle("host", host.saveState())
        putBoolean("editing", editing)
        putString("original", original)
        putString("draft", data?.encode())
        putInt("selected", model.state.value.selected)
    }

    fun checkpoint(): Boolean {
        if (damaged || !editing) return false
        return try { recovery.reserve(snapshot()) } catch (_: Exception) { false }
    }

    fun releaseCheckpoint() {
        if (!damaged) recovery.release()
    }

    init {
        val registry = a.savedStateRegistry
        val restored = registry.consumeRestoredStateForKey("widgetEdit")
        recovery.readReservation(restored)
        val state = try { recovery.restore() ?: recovery.current(restored) } catch (_: Exception) {
            damaged = true
            warn("編集中の配置を読み込めません。ウィジェットの削除を保留しています")
            null
        }
        if (state != null || editing) {
            model.reload()
            if (state != null && host.restoreState(state.getBundle("host"))) {
                if (state.getBoolean("editing") && model.restore(
                        state.getString("original"), state.getString("draft"), state.getInt("selected", -1)
                    )) {
                    host.startEdit()
                    interrupted = host.awaitingResult()
                } else if (state.getBoolean("editing")) {
                    damaged = true
                    conflict = !recovering && original != null && original != state.getString("original") &&
                        runCatching {
                            val ids = mutableSetOf<Int>()
                            WidgetRecovery.collect(BoardGrid.decode(state.getString("original")), ids)
                            WidgetRecovery.collect(BoardGrid.decode(state.getString("draft")), ids)
                        }.isSuccess && WidgetRecovery.references(prefs) != null
                    if (!conflict) WidgetRecovery.deferCleanup()
                } else host.abortRestoration()
            } else if (state?.containsKey("host") == true || state?.getBoolean("editing") == true) {
                // A temporarily missing provider is not proof that its ID is unused.
                damaged = true
                WidgetRecovery.deferCleanup()
            }
            if (!editing && state?.getBoolean("editing") == true)
                warn("配置を再開できませんでした。保存済みの配置を確認してください")
            if (!editing && !damaged && state?.containsKey("host") == true) releaseCheckpoint()
        }
        recovery.pruneRemovedTasks()
        host.reconcile()
        registry.registerSavedStateProvider("widgetEdit") {
            saved = editing || host.waiting()
            if (saved) {
                val persisted = editing && checkpoint()
                snapshot().apply {
                    putBoolean("checkpointed", persisted)
                    recovery.writeReservation(this)
                }
            } else Bundle()
        }
        a.lifecycle.addObserver(this)
    }

    override fun onResume(owner: LifecycleOwner) {
        host.foreground()
        // Results are delivered before resume. A restored external request with no result
        // must not leave the editor permanently blocked or assume configuration succeeded.
        if (interrupted) {
            interrupted = false
            host.interrupted()
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        saved = false
        host.listen(true)
        generation++
    }
    override fun onStop(owner: LifecycleOwner) {
        if (editing && !a.isFinishing) {
            saved = checkpoint() || saved
            if (!saved) warn("編集中の配置を一時保存できませんでした")
        }
        host.listen(false)
    }
    override fun onDestroy(owner: LifecycleOwner) {
        if (a.isFinishing && (editing || host.waiting())) releaseCheckpoint()
        host.close(saved && !a.isFinishing)
    }

    fun result(requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        if (requestCode != HostedWidgets.BIND && requestCode != HostedWidgets.CONFIG) return false
        if (host.matches(requestCode)) interrupted = false
        host.result(requestCode, resultCode, data)
        return true
    }

    fun discardConflict() {
        if (!conflict || WidgetRecovery.references(prefs) == null) return
        conflict = false
        damaged = false
        releaseCheckpoint()
        host.abortRestoration()
        host.reconcile()
        begin()
    }

    fun begin() {
        if (editing) return
        if (conflict) return
        if (damaged) return warn("編集中の配置を読み込めません。保存データを確認してください")
        cell = 0
        model.begin()
        if (editing) host.startEdit()
    }
    fun discard() {
        if (editing) host.discard()
        model.reload()
    }
    fun save(): Boolean {
        if (host.waiting()) {
            warn("ウィジェットの追加が終わるまでお待ちください")
            return false
        }
        val expired = model.save() ?: return false
        releaseCheckpoint()
        host.finishEdit(expired)
        return true
    }
    fun problem(index: Int, tile: Tile): String? {
        val grid = data ?: return "配置を読み込めませんでした"
        if (index !in grid.items.indices) return "配置が変わりました"
        if (!tile.fits(grid.columns)) return "グリッドの範囲外です"
        if (!grid.vacant(index, tile) && grid.swapTarget(index, tile) < 0) return "ほかのウィジェットと重なります"
        if (tile.key().startsWith("widget:") && !host.resize(tile, grid.items[index]))
            return "提供元が対応していないサイズです"
        return null
    }
}
