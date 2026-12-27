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
    override val original get() = model.original
    override val data get() = model.state.value.grid
    private var saved = false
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

    init {
        val registry = a.savedStateRegistry
        val state = registry.consumeRestoredStateForKey("widgetEdit")
        if (state != null) {
            model.reload()
            if (host.restoreState(state.getBundle("host"))) {
                if (state.getBoolean("editing") && model.restore(
                        state.getString("original"), state.getString("draft"), state.getInt("selected", -1)
                    )) host.startEdit()
                else host.discard()
            }
            if (state.getBoolean("editing") && !editing) warn("配置を再開できませんでした。保存済みの配置を確認してください")
        }
        registry.registerSavedStateProvider("widgetEdit") {
            saved = editing || host.waiting()
            Bundle().apply {
                if (saved) {
                    putBundle("host", host.saveState())
                    putBoolean("editing", editing)
                    if (editing) {
                        putString("original", original)
                        putString("draft", data?.encode())
                        putInt("selected", model.state.value.selected)
                    }
                }
            }
        }
        a.lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        saved = false
        host.listen(true)
        generation++
    }
    override fun onStop(owner: LifecycleOwner) = host.listen(false)
    override fun onDestroy(owner: LifecycleOwner) = host.close(saved && !a.isFinishing)

    fun result(requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        if (requestCode != HostedWidgets.BIND && requestCode != HostedWidgets.CONFIG) return false
        host.result(requestCode, resultCode, data)
        return true
    }

    fun begin() {
        if (editing) return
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
