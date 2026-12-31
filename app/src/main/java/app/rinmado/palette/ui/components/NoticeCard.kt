/**
 * 判断: 展開とドラッグ変位は外部状態。確定した消去は即時に呼び出し側へ渡し、OSの再照合・結果に従う。
 * 判断: 消去できない通知はSpace.xsまでの追従に制限し、指を離したら元へ戻す。
 * 判断: スワイプには可視の消去ボタン、折りたたみには開閉ボタンを併設する。
 */
package app.rinmado.palette.ui.components

import android.content.res.Configuration
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.rinmado.palette.ui.theme.Duration
import app.rinmado.palette.ui.theme.Ease
import app.rinmado.palette.ui.theme.Ratio
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space
import app.rinmado.palette.ui.theme.motionTween
import app.rinmado.palette.ui.theme.rememberMotionScale
import kotlin.math.abs

/**
 * [onStateChange] はホストで state = update(state) と即時反映する。消去は [onDismiss] へ即時に通知する。
 * [onOpen] は元アプリを開く要求。NoticeDetailへの遷移には接続しない。
 * [onDismiss] と [onOpen] の実処理では既存通知との再照合が必要。
 */
@Composable
fun NoticeCard(
    notice: NoticeData,
    state: NoticeCardState,
    onStateChange: ((NoticeCardState) -> NoticeCardState) -> Unit,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {},
) {
    val feedback = LocalHapticFeedback.current
    val scale = rememberMotionScale()
    val latestState by rememberUpdatedState(state)
    val changeState by rememberUpdatedState(onStateChange)
    val requestDismiss by rememberUpdatedState(onDismiss)
    val dismissible by rememberUpdatedState(notice.dismissible)
    var width by remember { mutableIntStateOf(0) }
    val limitedDragPx = with(LocalDensity.current) { Space.xs.toPx() }
    val desiredOffset = state.dragFraction.coerceIn(-1f, 1f) * width
    val offset = if (notice.dismissible) desiredOffset else desiredOffset.coerceIn(-limitedDragPx, limitedDragPx)
    val fade = if (notice.dismissible) 1f - abs(state.dragFraction).coerceIn(0f, 1f) else 1f
    val thresholdReached = notice.dismissible && abs(state.dragFraction) >= Ratio.dismissThreshold

    Box(modifier.fillMaxWidth().clipToBounds()
        .onSizeChanged { width = it.width }
        .clip(MaterialTheme.shapes.medium)
        .background(if (thresholdReached) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerLow)
        .pointerInput(notice.id) {
            var drag = 0f
            detectHorizontalDragGestures(
                onDragStart = { drag = latestState.dragFraction },
                onDragCancel = { changeState { it.copy(dragFraction = 0f) } },
                onDragEnd = {
                    val shouldDismiss = dismissible && abs(drag) >= Ratio.dismissThreshold
                    changeState { it.copy(dragFraction = 0f) }
                    if (shouldDismiss) {
                        feedback.performHapticFeedback(HapticFeedbackType.Confirm)
                        requestDismiss()
                    }
                },
            ) { change, amount ->
                if (width > 0) {
                    change.consume()
                    val wasPastThreshold = abs(drag) >= Ratio.dismissThreshold
                    drag = (drag + amount / width).coerceIn(-1f, 1f)
                    if (dismissible && !wasPastThreshold && abs(drag) >= Ratio.dismissThreshold) {
                        feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                    val fraction = drag
                    changeState { it.copy(dragFraction = fraction) }
                }
            }
        }) {
        if (thresholdReached) Text("消去",
            Modifier.align(if (offset >= 0f) Alignment.CenterStart else Alignment.CenterEnd).padding(Space.m),
            color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.labelLarge)
        Surface(
            modifier = Modifier.fillMaxWidth().graphicsLayer { translationX = offset; alpha = fade },
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.medium,
        ) {
            Column(Modifier.animateContentSize(motionTween(Duration.medium2, Ease.standard, scale))
                .padding(horizontal = Space.m, vertical = Space.s),
                verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    Box(Modifier.size(Size.cardIcon), contentAlignment = Alignment.Center) { icon() }
                    Text(notice.appName, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(notice.timeLabel, style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    IconButton(onClick = { onStateChange { it.copy(expanded = !it.expanded) } },
                        modifier = Modifier.size(Size.touch)) {
                        Text(if (state.expanded) "⌃" else "⌄",
                            Modifier.semantics { contentDescription = if (state.expanded) "折りたたみ" else "展開" })
                    }
                }
                Column(Modifier.fillMaxWidth().heightIn(min = Size.touch)
                    .combinedClickable(
                        onClickLabel = if (state.expanded) "折りたたみ" else "シート内で展開",
                        onClick = { onStateChange { it.copy(expanded = !it.expanded) } },
                        onLongClick = onLongClick,
                        onLongClickLabel = "選択",
                        hapticFeedbackEnabled = true,
                    )) {
                    if (notice.title.isNotBlank()) Text(notice.title, style = MaterialTheme.typography.titleMedium,
                        maxLines = if (state.expanded) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis)
                    Text(if (state.expanded) notice.body else notice.summary, style = MaterialTheme.typography.bodyLarge,
                        color = if (notice.bodyHidden) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = if (state.expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
                }
                if (notice.bodyHidden && onSettings != null) {
                    TextButton(onClick = onSettings, modifier = Modifier.align(Alignment.End)) { Text("設定") }
                }
                if (state.expanded) {
                    Button(onClick = onOpen, elevation = null,
                        modifier = Modifier.fillMaxWidth().heightIn(min = Size.touch)) {
                        Text("元アプリで開く")
                    }
                    actions()
                    if (notice.dismissible) TextButton(onClick = {
                        feedback.performHapticFeedback(HapticFeedbackType.Confirm)
                        onDismiss()
                    },
                        modifier = Modifier.fillMaxWidth().heightIn(min = Size.touch)) {
                        Text("この通知を消す", color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    TextButton(onClick = onOpen,
                        modifier = Modifier.align(Alignment.End).heightIn(min = Size.touch)) {
                        Text("元アプリで開く")
                    }
                }
            }
        }
    }
}

@Preview(name = "Light 1.0", showBackground = true)
@Preview(name = "Dark 1.0", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Light 2.0", fontScale = 2f, showBackground = true)
@Preview(name = "Dark 2.0", uiMode = Configuration.UI_MODE_NIGHT_YES, fontScale = 2f, showBackground = true)
@Composable
internal fun NoticeCardPreview() = CatalogPreview {
    val notice = NoticeData("bank", "銀行", "2分前", "ログインの確認", "新しい端末からログインしました。",
        "新しい端末からログインしました。心当たりがない場合は、アプリの窓口へ連絡してください。")
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        listOf(NoticeCardState(), NoticeCardState(expanded = true),
            NoticeCardState(dragFraction = Ratio.dismissThreshold), NoticeCardState(dragFraction = -Ratio.dismissThreshold)).forEach { state ->
            NoticeCard(notice, state, {}, {}, {}, { CatalogIcon() })
        }
    }
}
