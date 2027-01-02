package app.rinmado.palette

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rinmado.palette.NoticeListener.Item
import app.rinmado.palette.ui.components.NoticeStripState
import app.rinmado.palette.ui.theme.Timing
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class NoticeState(
    val items: List<Item> = emptyList(),
    val stripItems: List<Item> = items,
    val strip: NoticeStripState = NoticeStripState(0),
    val detailId: String? = null,
    val permitted: Boolean = false,
    val enabled: Boolean = true,
    val autoAdvance: Boolean = true,
    val active: Boolean = false,
)

internal val Item.identity get() = "${time()}:${pkg()}:${id()}"

internal fun NoticeState.filtered(pkg: String?) = items.filter { pkg == null || it.pkg() == pkg }

private val Item.replyKey get() = pkg() to id()

class NoticeViewModel : ViewModel() {
    // Keep drafts only while the reply surface and notification are both present.
    private val drafts = mutableStateMapOf<Pair<String, String>, String>()
    internal fun draft(item: Item) = drafts[item.replyKey].orEmpty()
    internal fun editDraft(item: Item, value: String) {
        if (value.isEmpty()) drafts.remove(item.replyKey)
        else if (item.canReply() && item in state.value.items) drafts[item.replyKey] = value
    }
    internal fun clearDrafts() = drafts.clear()

    private val mutable = MutableStateFlow(NoticeState())
    internal val state = mutable.asStateFlow()
    private var context: android.app.Application? = null
    private var retry: Job? = null
    private val observer = Runnable { context?.let(::refresh) }

    fun resume(activity: Context) {
        val app = activity.applicationContext as android.app.Application
        context = app
        NoticeListener.observers.add(observer)
        val prefs = app.getSharedPreferences("rinmado", 0)
        val enabled = prefs.getBoolean(NoticeListener.ENABLED, true)
        NoticeLearning.prune(prefs)
        if (enabled) NoticeListener.reconnect(app)
        refresh(app)
        retry?.cancel()
        // Keyguard and the listener may lag behind USER_PRESENT on Fold.
        if (enabled && state.value.permitted && !NoticeListener.ready(app)) {
            retry = viewModelScope.launch {
                for (attempt in 1..6) {
                    delay(150L * attempt)
                    if (NoticeListener.ready(app)) {
                        refresh(app)
                        break
                    }
                }
            }
        }
    }

    fun pause() {
        retry?.cancel()
        clearDrafts()
        context = null
        NoticeListener.observers.remove(observer)
        mutable.value = NoticeState()
    }

    override fun onCleared() = pause()

    fun refresh(activity: Context) {
        if (context == null) return
        val prefs = activity.getSharedPreferences("rinmado", 0)
        val permitted = NoticeListener.permitted(activity)
        val enabled = prefs.getBoolean(NoticeListener.ENABLED, true)
        val learn = prefs.getBoolean(NoticeLearning.ENABLED, false)
        if (learn && (!permitted || !enabled)) NoticeLearning.revoked(prefs)
        // Importance is transient display metadata, never part of Item.equals or action validation.
        val importance = if (learn && permitted && enabled) mutableMapOf<String, Int>() else null
        val fresh = if (permitted && enabled) NoticeListener.snapshot(activity, importance) else emptyList()
        val scores = if (importance != null && fresh.size > 1) NoticeLearning.scores(prefs, fresh) else emptyMap()
        accept(fresh, permitted, enabled, prefs.getBoolean(NoticeListener.ADVANCE, true),
            importance.orEmpty(), scores)
    }

    internal fun accept(
        fresh: List<Item>, permitted: Boolean = true, enabled: Boolean = true, autoAdvance: Boolean = true,
        importance: Map<String, Int> = emptyMap(), scores: Map<String, Int> = emptyMap(),
    ) {
        val items = if (enabled && permitted) fresh.toList() else emptyList()
        if (drafts.isNotEmpty()) {
            val live = items.filter { it.canReply() }.map { it.replyKey }.toSet()
            drafts.keys.toList().filterNot(live::contains).forEach(drafts::remove)
        }
        mutable.update { old ->
            val sameOrder = old.items == items || old.items.map { it.identity } == items.map { it.identity }
            val ordered = when {
                scores.values.none { it > 0 } -> items
                // A rank or body update alone must not reshuffle a running cycle.
                sameOrder && old.stripItems == old.items -> items
                sameOrder -> {
                    val current = items.associateBy { it.identity }
                    old.stripItems.map { current.getValue(it.identity) }
                }
                // Choose the first candidate on resume. A live new arrival still leads
                // the next cycle, even when the user often opens another app.
                old.items.isEmpty() -> NoticePriority.order(items, importance, scores)
                else -> items.take(1) + NoticePriority.order(items.drop(1), importance, scores)
            }
            val strip = if (old.stripItems == ordered) old.strip else {
                val shown = old.stripItems.getOrNull(old.strip.index)?.identity
                val retained = ordered.indexOfFirst { it.identity == shown }
                val browsing = old.strip.interactionActive || old.strip.lastTouchUptimeMillis?.let {
                    SystemClock.uptimeMillis() - it < Timing.noticeResumeMillis
                } == true
                // Keep the notice being read during a gesture or manual browsing. A new
                // arrival still takes precedence in an untouched, idle strip.
                val next = if ((browsing || sameOrder) && retained >= 0) retained else 0
                old.strip.copy(generation = old.strip.generation + 1, index = next,
                    cycleComplete = if (sameOrder) old.strip.cycleComplete else false)
            }
            old.copy(items = items, stripItems = ordered, strip = strip, permitted = permitted, enabled = enabled,
                autoAdvance = autoAdvance, active = true)
        }
    }

    internal fun select(id: String) {
        mutable.update { it.copy(detailId = id) }
    }

    internal fun updateStrip(change: (NoticeStripState) -> NoticeStripState) {
        mutable.update { it.copy(strip = change(it.strip)) }
    }

    fun touch(action: Int) {
        if (action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_UP &&
            action != MotionEvent.ACTION_CANCEL) return
        if (state.value.items.size < 2 && !state.value.strip.interactionActive) return
        updateStrip { it.copy(lastTouchUptimeMillis = SystemClock.uptimeMillis(),
            interactionActive = action == MotionEvent.ACTION_DOWN, revision = it.revision + 1) }
    }

    internal fun dismiss(shown: List<Item>): Int {
        val app = context ?: return 0
        return dismissChecked(shown, { NoticeListener.dismiss(app, it) }, { refresh(app) })
    }

    // A cancellation request may fail or race a replacement. The OS remains authoritative.
    internal fun dismissChecked(shown: List<Item>, cancel: (List<Item>) -> Int, reload: () -> Unit): Int {
        val current = state.value.items.toSet()
        val allowed = shown.filter { it.clearable() && it in current }
        val count = if (allowed.isEmpty()) 0 else cancel(allowed)
        reload()
        return count
    }
}
