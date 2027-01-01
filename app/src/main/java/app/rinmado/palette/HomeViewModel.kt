package app.rinmado.palette

import android.os.Handler
import android.os.Looper
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import app.rinmado.palette.DeviceIndex.Entry
import app.rinmado.palette.ui.components.AbcKeyboardMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.ZonedDateTime
import java.util.concurrent.Executors
import java.util.concurrent.Future

internal data class HomeState(
    val value: TextFieldValue = TextFieldValue(),
    val hits: List<Entry> = emptyList(),
    val selection: Int = 0,
    val mode: AbcKeyboardMode = AbcKeyboardMode.Letters,
    val shift: Boolean = false,
    val ime: Boolean = false,
    val manual: Boolean = false,
    val busy: Boolean = false,
    val failure: String? = null,
    val catalogWarning: String? = null,
    val retryEnter: Boolean = false,
) {
    val editing get() = manual || ime || value.text.isNotEmpty()
    val selected get() = hits.getOrNull(selection)
    val committed get() = value.text.isNotBlank() && value.composition == null
    val ready get() = committed && !busy && failure == null
    val completeMiss get() = ready && hits.isEmpty() && catalogWarning == null
    val canSubmit get() = ready && (selected != null || completeMiss)
}

internal fun interface Finder { fun find(query: String): List<Entry> }

internal const val ENTER_WINDOW_MS = 800L
private val expandedSearchKinds = setOf(DeviceIndex.Kind.SETTING, DeviceIndex.Kind.DORMANT_APP, DeviceIndex.Kind.SHORTCUT)

// Publish on the UI thread only. A queued index refresh must finish before a new search.
internal class HomeViewModel(private val injected: Finder? = null) : ViewModel() {
    private val worker = Executors.newSingleThreadExecutor()
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val requests = mutableListOf<Future<*>>()
    private var reloadJob: Future<*>? = null
    private fun cancelRequests() {
        requests.forEach { it.cancel(true) }
        requests.clear()
    }
    @Volatile private var generation = 0L
    @Volatile private var loadId = 0L
    private val mutable = MutableStateFlow(HomeState())
    val state = mutable.asStateFlow()
    // Only a composed offer for the current immutable state can authorize a
    // direct Web search. Any new search state invalidates the displayed choice.
    private var presentedWebProvider: Int? = null
    private var current: HomeState
        get() = mutable.value
        set(value) {
            if (presentedWebProvider != null && mutable.value != value) presentedWebProvider = null
            mutable.value = value
        }
    fun presentWebProvider(snapshot: HomeState, provider: Int?) {
        if (current === snapshot) presentedWebProvider = provider.takeIf { snapshot.completeMiss }
    }
    fun webProviderShown(snapshot: HomeState): Int? =
        presentedWebProvider.takeIf { current === snapshot }
    private val catalog = MutableStateFlow<Catalog.Data?>(null)
    val apps = catalog.asStateFlow()
    private var source: Catalog? = null
    private class Pending(val target: String?, val deadline: Long, val action: (Entry?) -> Unit)
    private var pending: Pending? = null
    fun bind(model: Catalog): Catalog = source ?: model.also { source = it }
    fun reload(clockTick: Boolean = false) {
        val model = source ?: return
        val job = ++loadId
        cancelRequests()
        reloadJob?.cancel(true)
        reloadJob = worker.submit {
            if (job != loadId) return@submit
            try {
                val data = model.load(clockTick) { core ->
                    main.post {
                        if (job == loadId) {
                            catalog.value = currentCatalog(model, core)
                        }
                    }
                }
                val packages = data.all().mapNotNull { it.icon()?.packageName }.toSet()
                main.post {
                    if (job == loadId) {
                        if (NoticeListener.includeNew(model.prefs, packages)) NoticeListener.changed()
                        catalog.value = currentCatalog(model, data)
                        current = current.copy(catalogWarning =
                            if (data.unavailable()) "一部の検索先を読み込めませんでした" else null)
                    }
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (_: RuntimeException) {
                model.invalidate()
                main.post {
                    if (job == loadId) {
                        catalog.value = null
                        current = current.copy(catalogWarning = "アプリ一覧を読み込めませんでした")
                    }
                }
            }
        }
        change(current.value, true)
    }
    private fun currentCatalog(model: Catalog, data: Catalog.Data): Catalog.Data =
        if (data.event() != null && !model.canReadEvents())
            Catalog.Data(data.all(), data.quick(), null, data.scene(), data.unavailable(), data.sceneReason())
        else data
    fun record(entry: Entry, query: String, complete: () -> Unit) {
        val model = source ?: return
        val now = java.time.ZonedDateTime.now()
        val choice = HabitSettings.resolve(model.habits, model.prefs, now)
        val displayed = catalog.value
        // Recheck at the time of the launch. The displayed catalog may predate a connection change.
        val scene = if (displayed?.scene() == choice.scene().id() && displayed.sceneReason() == choice.reason())
            choice.learningScene() else ""
        val time = now.toInstant().toEpochMilli()
        model.habits.recordLater(entry.id(), entry.icon().packageName, time, scene, query) {
            main.post(complete)
        }
    }
    fun forgetPackage(packageName: String, complete: (Boolean) -> Unit) {
        source?.habits?.forgetLater(packageName) { ok -> main.post { complete(ok) } }
    }
    fun forgetHistory(complete: (Boolean) -> Unit) {
        source?.habits?.forgetAllLater { ok -> main.post { complete(ok) } }
    }

    fun reset(ime: Boolean = false) {
        generation++
        pending = null
        cancelRequests()
        current = HomeState(ime = ime, catalogWarning = current.catalogWarning)
    }
    fun keyboard(mode: AbcKeyboardMode, shift: Boolean = false) {
        pending = null
        current = current.copy(mode = mode, shift = shift)
    }
    fun input(ime: Boolean, manual: Boolean = false) {
        pending = null
        current = current.copy(ime = ime, mode = AbcKeyboardMode.Letters, shift = false, manual = manual, value = current.value.copy(composition = null))
    }
    fun type(insert: String) {
        val v = current.value
        val change = KeyInput.change(v.text, v.selection.start, v.selection.end, insert) ?: return
        change(TextFieldValue(v.text.replaceRange(change.start(), change.end(), insert),
            TextRange(change.start() + insert.length)))
        current = current.copy(shift = false)
    }
    fun change(v: TextFieldValue, force: Boolean = false) {
        if (v.composition != null) pending = null
        if (current.value.text == v.text && !force) {
            current = current.copy(value = v)
            return
        }
        // On the serial worker, share a pending provider read across keystrokes.
        // Reload, reset and destruction still cancel it. Stale generations cannot publish.
        if (source?.preparingSources() != true) cancelRequests()
        val id = if (force && current.value.text == v.text) {
            // Retain only app rows. A refresh may have been triggered by a permission change.
            val selected = current.selected
            val kept = if (selected?.kind() == DeviceIndex.Kind.APP)
                current.hits.filter { it.kind() == DeviceIndex.Kind.APP } else emptyList()
            current = current.copy(hits = kept, selection = kept.indexOf(selected).coerceAtLeast(0),
                busy = v.text.isNotBlank(), failure = null)
            ++generation
        } else begin(v)
        if (v.text.isBlank()) return
        val finder = injected ?: source?.let { Finder(it::find) } ?: return
        requests.removeAll { it.isDone }
        requests += worker.submit {
            if (generation != id) return@submit
            try {
                val found = finder.find(v.text)
                val partial = source?.incomplete() == true
                main.post {
                    if (generation != id) return@post
                    // A settings change can race the provider or the main-thread message queue.
                    val agenda = catalog.value
                    val revoked = (agenda?.event() != null || found.any { it.kind() == DeviceIndex.Kind.EVENT }) &&
                        source?.canReadEvents() == false
                    if (revoked) {
                        pending = null
                        if (agenda != null) catalog.value = Catalog.Data(agenda.all(), agenda.quick(), null,
                            agenda.scene(), agenda.unavailable(), agenda.sceneReason())
                    }
                    val denied = if (found.any { it.kind() in expandedSearchKinds })
                        expandedSearchKinds.filter { kind -> found.any { it.kind() == kind } && source?.allowed(kind) == false }
                    else emptyList()
                    if (partial || revoked || denied.isNotEmpty())
                        current = current.copy(catalogWarning = "一部の検索先を読み込めませんでした")
                    publish(id, if (revoked || denied.isNotEmpty())
                        found.filterNot { it.kind() in denied || revoked && it.kind() == DeviceIndex.Kind.EVENT } else found)
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (_: RuntimeException) {
                main.post { if (generation == id) {
                    pending = null
                    current = current.copy(hits = emptyList(), selection = 0, busy = false, failure = "検索できませんでした")
                } }
            }
        }
    }
    fun begin(v: TextFieldValue): Long {
        pending = null
        current = current.copy(value = v, hits = emptyList(), selection = 0,
            busy = v.text.isNotBlank(), failure = null, retryEnter = false)
        return ++generation
    }
    fun publish(id: Long, results: List<Entry>) {
        if (generation != id) return
        val selected = current.selected?.id()
        val index = results.indexOfFirst { it.id() == selected }.coerceAtLeast(0)
        current = current.copy(hits = results, selection = index, busy = false, failure = null)
        val deferred = pending ?: return
        pending = null
        if (!current.canSubmit) return
        if (deferred.deadline < android.os.SystemClock.uptimeMillis() ||
            deferred.target != null && deferred.target != current.selected?.id()) {
            current = current.copy(retryEnter = true)
        } else deferred.action(current.selected)
    }
    fun select(delta: Int) {
        pending = null
        if (current.hits.isNotEmpty())
            current = current.copy(selection = (current.selection + delta).coerceIn(current.hits.indices))
    }
    fun enter(action: (Entry?) -> Unit) {
        if (!current.committed || current.failure != null) return
        current = current.copy(retryEnter = false)
        if (!current.busy) {
            if (current.canSubmit) action(current.selected)
            return
        }
        if (pending != null) return
        val deadline = android.os.SystemClock.uptimeMillis() + ENTER_WINDOW_MS
        val request = Pending(current.selected?.id(), deadline, action)
        pending = request
        main.postAtTime({
            if (pending === request) {
                pending = null
                current = current.copy(retryEnter = true)
            }
        }, deadline)
    }
    fun cancelEnter() { pending = null }
    override fun onCleared() {
        reset()
        loadId++
        worker.shutdownNow()
    }
}

internal data class Info(val now: ZonedDateTime, val scene: String = "通常・よく開く順", val agenda: Entry? = null)
internal class InfoViewModel : ViewModel() {
    private val mutable = MutableStateFlow(Info(ZonedDateTime.now()))
    val state = mutable.asStateFlow()
    fun tick() { mutable.value = mutable.value.copy(now = ZonedDateTime.now()) }
    fun update(scene: String, agenda: Entry?, now: ZonedDateTime = ZonedDateTime.now()) { mutable.value = Info(now, scene, agenda) }
}
