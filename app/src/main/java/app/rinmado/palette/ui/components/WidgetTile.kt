/**
 * ウィジェットの表示・選択・ドラッグ状態を描く枠。配置座標とサイズは呼び出し元が所有する。
 * 判断: 移動量はpxで返す。gridCellSizeはセルのピッチ、snappedCellはホストが受理したセル座標。
 * 判断: グリッドの丸め・境界・配置可否は配置ロジックに委ね、確定セルの変化で吸着を知らせる。
 * 判断: ハンドルの見た目は指定サイズ、操作領域は size.touch。タップでもサイズ変更を要求できる。
 * 判断: タップで選択、長押しなら同じ指で移動開始。選択後はすぐドラッグできる。
 * 判断: 小さいセルでは8個のタッチ領域を重ねず、辺と中央を一つの操作域で判定する。「調整」からも伸縮できる。
 * 判断: 配置不可でも移動し直せる。ドラッグ中は zIndex と scale のみを変え、影を使わない。
 */
package app.rinmado.palette.ui.components

import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import app.rinmado.palette.ui.theme.Duration
import app.rinmado.palette.ui.theme.Ease
import app.rinmado.palette.ui.theme.Ratio
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space
import app.rinmado.palette.ui.theme.motionTween
import app.rinmado.palette.ui.theme.rememberMotionScale

@Composable
fun WidgetTile(
    state: WidgetTileState,
    onSelect: () -> Unit,
    gridCellSize: DpSize,
    snappedCell: IntOffset,
    onDragStart: (Offset?) -> Unit,
    onDragBy: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onResizeRequest: (ResizeHandle) -> Unit,
    onResizeStart: (ResizeHandle) -> Unit,
    onResizeBy: (ResizeHandle, Offset) -> Unit,
    onResizeEnd: () -> Unit,
    onResizeCancel: () -> Unit,
    modifier: Modifier = Modifier,
    gridMode: Boolean = false,
    compact: Boolean = false,
    horizontal: Boolean = true,
    vertical: Boolean = true,
    homeTap: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val feedback = LocalHapticFeedback.current
    require(gridCellSize.width > Size.zero && gridCellSize.height > Size.zero)
    val cell = with(LocalDensity.current) { Offset(gridCellSize.width.toPx(), gridCellSize.height.toPx()) }
    var previousCell by remember { mutableStateOf(snappedCell) }
    LaunchedEffect(snappedCell, state.status) {
        if (state.status != WidgetStatus.Normal && snappedCell != previousCell) {
            feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
        previousCell = snappedCell
    }
    fun moveByCell(dx: Int, dy: Int): Boolean {
        onSelect()
        onDragStart(null)
        onDragBy(Offset(cell.x * dx, cell.y * dy))
        onDragEnd()
        return true
    }
    fun resizeByCell(handle: ResizeHandle, dx: Int, dy: Int): Boolean {
        onSelect()
        onResizeStart(handle)
        onResizeBy(handle, Offset(cell.x * dx, cell.y * dy))
        onResizeEnd()
        return true
    }
    val motionScale = rememberMotionScale()
    val dragging = state.status == WidgetStatus.Dragging
    val selected = state.status != WidgetStatus.Normal
    val scale by animateFloatAsState(
        targetValue = if (dragging) Ratio.widgetDragging else 1f,
        animationSpec = motionTween(Duration.short3, Ease.standard, motionScale),
        label = "WidgetScale",
    )
    val start by rememberUpdatedState(onDragStart)
    val drag by rememberUpdatedState(onDragBy)
    val end by rememberUpdatedState(onDragEnd)
    val cancel by rememberUpdatedState(onDragCancel)
    val resizeRequest by rememberUpdatedState(onResizeRequest)
    val resizeStart by rememberUpdatedState(onResizeStart)
    val resize by rememberUpdatedState(onResizeBy)
    val resizeEnd by rememberUpdatedState(onResizeEnd)
    val resizeCancel by rememberUpdatedState(onResizeCancel)
    val small by rememberUpdatedState(compact)
    val isSelected by rememberUpdatedState(selected)
    val select by rememberUpdatedState(onSelect)
    val colors = MaterialTheme.colorScheme
    val outline = if (state.status == WidgetStatus.Unavailable) colors.error else colors.primary
    Box(
        modifier
            .sizeIn(
                minWidth = if (selected && !gridMode) Size.widgetMinimum else Size.touch,
                minHeight = if (selected && !gridMode) Size.widgetMinimum else Size.touch,
            )
            .zIndex(if (dragging || state.status == WidgetStatus.Unavailable) 1f else 0f)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (selected) Modifier.border(Size.selectionStroke, outline, MaterialTheme.shapes.medium) else Modifier)
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("上へ1セル移動") { moveByCell(0, -1) },
                    CustomAccessibilityAction("下へ1セル移動") { moveByCell(0, 1) },
                    CustomAccessibilityAction("左へ1セル移動") { moveByCell(-1, 0) },
                    CustomAccessibilityAction("右へ1セル移動") { moveByCell(1, 0) },
                ) + buildList {
                    if (selected && (horizontal || vertical)) {
                        add(CustomAccessibilityAction("位置とサイズを調整") {
                            onResizeRequest(if (horizontal) ResizeHandle.Right else ResizeHandle.Bottom)
                            true
                        })
                    }
                    if (horizontal) {
                        add(CustomAccessibilityAction("幅を1セル広げる") { resizeByCell(ResizeHandle.Right, 1, 0) })
                        add(CustomAccessibilityAction("幅を1セル狭める") { resizeByCell(ResizeHandle.Right, -1, 0) })
                    }
                    if (vertical) {
                        add(CustomAccessibilityAction("高さを1セル増やす") { resizeByCell(ResizeHandle.Bottom, 0, 1) })
                        add(CustomAccessibilityAction("高さを1セル減らす") { resizeByCell(ResizeHandle.Bottom, 0, -1) })
                    }
                }
                contentDescription = state.label
                stateDescription = when (state.status) {
                    WidgetStatus.Normal -> "通常"
                    WidgetStatus.Selected -> "選択中"
                    WidgetStatus.Dragging -> "ドラッグ中"
                    WidgetStatus.Unavailable -> "配置不可"
                }
            }
            .clickable(role = Role.Button, onClick = homeTap ?: onSelect)
            .pointerInput(horizontal, vertical) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val held = !isSelected
                    if (held) {
                        if (homeTap == null) {
                            awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                        } else {
                            // RemoteViews consume DOWN. Observe before interop, yielding to a tap,
                            // scrolling or a second finger until the platform hold timeout.
                            val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val p = event.changes.singleOrNull() ?: break
                                    if (!p.pressed || p.isConsumed || p.id != down.id ||
                                        (p.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                                }
                                true
                            }
                            if (released == true) return@awaitEachGesture
                        }
                        feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        select()
                    }
                    val dx = if (small) minOf(Size.touch.toPx() / 2, size.width / 4f) else Size.touch.toPx()
                    val dy = if (small) minOf(Size.touch.toPx() / 2, size.height / 4f) else Size.touch.toPx()
                    val x = down.position.x
                    val y = down.position.y
                    val left = !held && horizontal && x <= dx
                    val right = !held && horizontal && x >= size.width - dx
                    val top = !held && vertical && y <= dy
                    val bottom = !held && vertical && y >= size.height - dy
                    val handle = when {
                        left && top -> ResizeHandle.TopLeft
                        right && top -> ResizeHandle.TopRight
                        left && bottom -> ResizeHandle.BottomLeft
                        right && bottom -> ResizeHandle.BottomRight
                        left -> ResizeHandle.Left
                        right -> ResizeHandle.Right
                        top -> ResizeHandle.Top
                        bottom -> ResizeHandle.Bottom
                        else -> null
                    }
                    // A selected widget owns the gesture before the parent's vertical scroll.
                    // A short tap still reaches the button. Do not consume a free canvas swipe.
                    var started = false
                    var finished = false
                    var pending = Offset.Zero
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed || event.changes.size != 1) break
                            if (!change.pressed) {
                                if (started || held) {
                                    change.consume()
                                } else if (small && handle != null) {
                                    change.consume()
                                    resizeRequest(handle)
                                }
                                finished = true
                                break
                            }
                            pending += change.position - change.previousPosition
                            if (!started) {
                                if (!held && pending.getDistance() < viewConfiguration.touchSlop) continue
                                if (handle == null) start(down.position) else resizeStart(handle)
                                started = true
                            }
                            change.consume()
                            if (handle == null) drag(pending) else resize(handle, pending)
                            pending = Offset.Zero
                        }
                    } finally {
                        if (started) when {
                            handle == null && finished -> end()
                            handle == null -> cancel()
                            finished -> resizeEnd()
                            else -> resizeCancel()
                        }
                    }
                }
            },
    ) {
        Box(Modifier.padding(if (gridMode) Size.zero else if (selected) Space.l else Space.m)) { content() }
        if (selected) {
            ResizeHandle.entries.forEach { handle ->
                if (!horizontal && handle != ResizeHandle.Top && handle != ResizeHandle.Bottom) return@forEach
                if (!vertical && handle != ResizeHandle.Left && handle != ResizeHandle.Right) return@forEach
                val alignment = when (handle) {
                    ResizeHandle.TopLeft -> AbsoluteAlignment.TopLeft
                    ResizeHandle.Top -> Alignment.TopCenter
                    ResizeHandle.TopRight -> AbsoluteAlignment.TopRight
                    ResizeHandle.Left -> AbsoluteAlignment.CenterLeft
                    ResizeHandle.Right -> AbsoluteAlignment.CenterRight
                    ResizeHandle.BottomLeft -> AbsoluteAlignment.BottomLeft
                    ResizeHandle.Bottom -> Alignment.BottomCenter
                    ResizeHandle.BottomRight -> AbsoluteAlignment.BottomRight
                }
                val direction = when (handle) {
                    ResizeHandle.TopLeft -> "左上"
                    ResizeHandle.Top -> "上"
                    ResizeHandle.TopRight -> "右上"
                    ResizeHandle.Left -> "左"
                    ResizeHandle.Right -> "右"
                    ResizeHandle.BottomLeft -> "左下"
                    ResizeHandle.Bottom -> "下"
                    ResizeHandle.BottomRight -> "右下"
                }
                if (compact) {
                    if (handle !in listOf(ResizeHandle.Top, ResizeHandle.Bottom, ResizeHandle.Left, ResizeHandle.Right)) return@forEach
                    Box(Modifier.align(alignment).size(Size.handle).background(outline, CircleShape))
                    return@forEach
                }
                Box(
                    Modifier.align(alignment).size(Size.touch)
                        .semantics { contentDescription = "サイズを変更 $direction" }
                        .clickable(role = Role.Button) { onResizeRequest(handle) },
                    contentAlignment = alignment,
                ) {
                    Box(Modifier.size(Size.handle).background(outline, CircleShape))
                }
            }
        }
    }
}

@Preview(name = "Widget Light 1", widthDp = 412, fontScale = 1f, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Widget Dark 1", widthDp = 412, fontScale = 1f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Widget Light 2", widthDp = 412, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Widget Dark 2", widthDp = 412, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun WidgetTilePreview() = CatalogPreview {
    WidgetStatus.entries.forEach { status ->
        WidgetTile(
            state = WidgetTileState("今日の予定", status),
            gridCellSize = DpSize(Size.touch, Size.touch), snappedCell = IntOffset.Zero,
            onSelect = {}, onDragStart = {}, onDragBy = {}, onDragEnd = {}, onDragCancel = {},
            onResizeRequest = {}, onResizeStart = {}, onResizeBy = { _, _ -> }, onResizeEnd = {}, onResizeCancel = {},
            modifier = Modifier.fillMaxWidth().padding(vertical = Space.xs),
        ) {
            Column {
                Text("今日の予定", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text("9:30 週次定例", style = MaterialTheme.typography.bodyMedium)
                Text("13:00 資料レビュー", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
