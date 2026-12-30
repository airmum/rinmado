/**
 * 判断: 通知は設定に従った表示値を新着順で受け取り、巡回位置と操作状態は呼び出し側が保持する。
 * 判断: 帯は検索欄の最小高さと文字サイズに合わせ、前後・一覧操作を同じ行に置く。
 * 判断: 本文を1行で優先し、非表示のときはアプリ名だけを残す。
 * 判断: 新着 generation 変更で最新へ戻し、自動送りは末尾から最新に戻った時点で停止する。
 * 判断: 手動送り後は待機復帰から再開し、外側のタッチ・入力・画面遷移も公開状態で停止させる。
 * 判断: 読み上げには省略前の情報を残す。
 */
package app.rinmado.palette.ui.components

import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import app.rinmado.palette.ui.theme.overWallpaper
import androidx.compose.material3.LocalTextStyle
import app.rinmado.palette.ui.theme.Duration
import app.rinmado.palette.ui.theme.LocalHomeStyle
import app.rinmado.palette.ui.theme.SignalOnRed
import app.rinmado.palette.ui.theme.SignalRed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import app.rinmado.palette.ui.theme.Ease
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space
import app.rinmado.palette.ui.theme.Timing
import app.rinmado.palette.ui.theme.motionTween
import app.rinmado.palette.ui.theme.rememberMotionScale
import kotlinx.coroutines.delay

@Composable
internal fun noticeBandHeight(): Dp {
    val lineHeight = MaterialTheme.typography.titleLarge.lineHeight
    return maxOf(Size.searchField, with(LocalDensity.current) { lineHeight.toDp() } + Space.xxs * 2)
}

/**
 * [onStateChange] は更新関数を受け取り、ホストで state = update(state) と即時反映する。
 * 更新関数にすることで、同じフレームの指離れと手動送りが互いの状態を上書きしない。
 * [talkBackEnabled] は実際のタッチ探索状態、[screenActive] は画面・Lifecycleの可視状態を渡す。
 * 外側の全タッチは state の lastTouchUptimeMillis / interactionActive / revision に反映する。
 * 1つの状態につきタイマーは1度だけ通知するため、反映されなくてもイベントを連打しない。
 */
@Composable
fun NoticeStrip(
    notices: List<NoticeData>,
    generation: Long,
    state: NoticeStripState,
    onStateChange: ((NoticeStripState) -> NoticeStripState) -> Unit,
    onOpen: (NoticeData) -> Unit,
    onShowAll: () -> Unit,
    icon: @Composable (NoticeData) -> Unit,
    talkBackEnabled: Boolean,
    modifier: Modifier = Modifier,
    idle: Boolean = true,
    inputActive: Boolean = false,
    screenActive: Boolean = true,
    autoAdvance: Boolean = true,
    clearBackground: Boolean = false,
) {
    val feedback = LocalHapticFeedback.current
    val scale = rememberMotionScale()
    val changeState by rememberUpdatedState(onStateChange)
    val currentNotices by rememberUpdatedState(notices)
    val currentGeneration by rememberUpdatedState(generation)
    val index = if (state.generation == generation) state.index.coerceIn(0, (notices.size - 1).coerceAtLeast(0)) else 0
    val notice = notices.getOrNull(index)
    val eligible = notices.size > 1 && idle && !inputActive && screenActive &&
        !talkBackEnabled && autoAdvance && scale > 0f && !state.interactionActive && !state.cycleComplete

    LaunchedEffect(generation, notices.map { it.id }, state, eligible, scale) {
        if (state.generation != generation || state.index != index) {
            changeState { current ->
                if (current != state) current else current.copy(generation = generation, index = 0,
                    cycleComplete = false, revision = current.revision + 1)
            }
            return@LaunchedEffect
        }
        if (!eligible) return@LaunchedEffect
        val elapsed = state.lastTouchUptimeMillis?.let {
            (SystemClock.uptimeMillis() - it).coerceAtLeast(0L)
        } ?: Timing.noticeResumeMillis
        // 閲覧間隔は実時間。アニメーション無効時は自動送りを行わない。
        delay(maxOf(Timing.noticeAdvanceMillis, (Timing.noticeResumeMillis - elapsed).coerceAtLeast(0L)))
        changeState { current ->
            if (current != state) current else current.advance(notices.size)
        }
    }

    fun interaction(pressed: Boolean) {
        val time = SystemClock.uptimeMillis()
        changeState { current -> current.copy(lastTouchUptimeMillis = time,
            interactionActive = pressed, revision = current.revision + 1) }
    }
    fun manual(delta: Int) {
        val items = currentNotices
        if (items.size < 2) return
        feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
        val time = SystemClock.uptimeMillis()
        changeState { current ->
            val oldIndex = if (current.generation == currentGeneration) current.index.coerceIn(0, items.lastIndex) else 0
            current.copy(generation = currentGeneration, index = (oldIndex + delta + items.size) % items.size,
                cycleComplete = false, lastTouchUptimeMillis = time, interactionActive = false,
                revision = current.revision + 1)
        }
    }
    val onInteraction by rememberUpdatedState(::interaction)
    val onManual by rememberUpdatedState(::manual)
    Surface(
        modifier = modifier.fillMaxWidth().height(noticeBandHeight())
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var pressed = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val next = event.changes.any { it.pressed }
                            if (next != pressed) {
                                pressed = next
                                onInteraction(next)
                            }
                        }
                    } finally {
                        if (pressed) onInteraction(false)
                    }
                }
            }
            .pointerInput(Unit) {
                var drag = 0f
                detectHorizontalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragCancel = { drag = 0f },
                    onDragEnd = {
                        if (drag != 0f) onManual(if (drag < 0f) 1 else -1)
                        drag = 0f
                    },
                ) { change, amount ->
                    change.consume()
                    drag += amount
                }
            },
        color = MaterialTheme.colorScheme.surface.copy(alpha = if (clearBackground) 0f else 1f),
    ) {
        BoxWithConstraints {
            val wide = maxWidth >= Size.inputPaneMinimum + Size.touch
            val showName = maxWidth >= Size.touch * 4 && LocalDensity.current.fontScale <= 1.3f
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.xxs), verticalAlignment = Alignment.CenterVertically) {
                if (notice == null) {
                    Text("そのまま入力して検索", style = MaterialTheme.typography.bodyMedium
                        .copy(color = MaterialTheme.colorScheme.onSurfaceVariant).overWallpaper(),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else {
                    AnimatedContent(
                        targetState = notice,
                        modifier = Modifier.weight(1f),
                        contentKey = { it.id },
                        transitionSpec = {
                            ((slideInVertically(motionTween(Duration.short4, Ease.emphasizedDecelerate, scale)) { it } +
                                fadeIn(motionTween(Duration.short4, Ease.emphasizedDecelerate, scale))) togetherWith
                                (slideOutVertically(motionTween(Duration.short4, Ease.emphasizedDecelerate, scale)) { -it } +
                                    fadeOut(motionTween(Duration.short4, Ease.emphasizedDecelerate, scale))))
                                .using(null)
                        },
                        label = "notice-strip",
                    ) { item ->
                        NoticeStripContent(item, index, notices.size, icon, showName = showName,
                            onOpen = { interaction(false); onOpen(item) })
                    }
                    if (notices.size > 1 && wide) {
                        NoticeStripArrow(previous = true, onClick = { manual(-1) })
                        NoticeStripArrow(previous = false, onClick = { manual(1) })
                    }
                    TextButton(onClick = { interaction(false); onShowAll() },
                        modifier = Modifier.height(Size.touch).widthIn(min = Size.touch, max = Size.touch * 2),
                        contentPadding = PaddingValues(horizontal = Space.xxs)) {
                        val signal = LocalHomeStyle.current.noticeBadge && !clearBackground
                        val count = "${notices.size}件"
                        val compact = LocalDensity.current.fontScale > 1.3f || notices.size >= 100
                        Text(if (compact) count else "$count ▴", maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = LocalTextStyle.current.copy(color = if (signal) SignalOnRed else MaterialTheme.colorScheme.primary).overWallpaper(),
                            modifier = (if (signal) Modifier.background(SignalRed, CircleShape)
                                .padding(horizontal = Space.xs, vertical = Space.xxs) else Modifier).clearAndSetSemantics { contentDescription = "通知一覧を開く、全${notices.size}件" })
                    }
                }
            }
        }
    }
}

/** 本文を優先し、送信元と時刻は詳細と読み上げに残す。 */
@Composable
private fun NoticeStripContent(
    item: NoticeData,
    index: Int,
    count: Int,
    icon: @Composable (NoticeData) -> Unit,
    showName: Boolean,
    onOpen: () -> Unit,
) {
    val text = if (item.bodyHidden) item.appName else item.summary.ifBlank { item.title.ifBlank { item.appName } }
    Row(Modifier.fillMaxWidth().height(noticeBandHeight())
        .clickable(onClickLabel = "通知を開く", onClick = onOpen)
        .clearAndSetSemantics {
            contentDescription = listOf(item.appName, item.timeLabel, item.title, text, "${index + 1}/$count")
                .filter { it.isNotBlank() }.distinct().joinToString("、")
            onClick(label = "通知を開く") { onOpen(); true }
        }.padding(start = Space.xs),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
        Box(Modifier.size(Size.icon), contentAlignment = Alignment.Center) { icon(item) }
        if (showName && !item.bodyHidden && item.appName != text) {
            Column(Modifier.weight(1f)) {
                Text(listOf(item.appName, item.timeLabel).filter(String::isNotBlank).joinToString(" · "),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant).overWallpaper())
                Text(text, style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface).overWallpaper(),
                    maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        } else Text(text, Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface).overWallpaper(),
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NoticeStripArrow(previous: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(Size.touch)) {
        Text(if (previous) "‹" else "›", style = LocalTextStyle.current.overWallpaper(),
            modifier = Modifier.semantics { contentDescription = if (previous) "前の通知" else "次の通知" })
    }
}

@Preview(name = "Light 1.0", widthDp = 412, showBackground = true)
@Preview(name = "Dark 1.0", widthDp = 412, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Light 2.0", widthDp = 412, fontScale = 2f, showBackground = true)
@Preview(name = "Dark 2.0", widthDp = 412, uiMode = Configuration.UI_MODE_NIGHT_YES, fontScale = 2f, showBackground = true)
@Composable
internal fun NoticeStripPreview() = CatalogPreview {
    val sample = NoticeData("bank", "銀行", "2分前", "ログインの確認", "新しい端末からログインしました。",
        "新しい端末からログインしました。心当たりがない場合は、アプリの窓口へ連絡してください。")
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        listOf(emptyList(), listOf(sample), List(3) { sample.copy(id = "notice-$it") },
            List(8) { sample.copy(id = "cycle-$it") }, List(3) { sample.copy(id = "complete-$it") }).forEachIndexed { position, list ->
            if (position == 3) Text("自動送り中", style = MaterialTheme.typography.labelMedium)
            NoticeStrip(list, 0L, NoticeStripState(0L, index = if (position == 3) 2 else 0, cycleComplete = position == 4), {}, {}, {},
                icon = { CatalogIcon() }, talkBackEnabled = false, screenActive = false)
        }
    }
}
