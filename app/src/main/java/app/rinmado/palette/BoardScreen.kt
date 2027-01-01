package app.rinmado.palette

import androidx.core.content.edit
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.semantics.onLongClick
import kotlin.math.abs

import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import app.rinmado.palette.BoardGrid.Tile
import app.rinmado.palette.ui.components.*
import app.rinmado.palette.ui.theme.Duration
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space
import app.rinmado.palette.ui.theme.dragSpring
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class BoardDialog { Add, Columns, Height, Adjust, Clock, Recover, Conflict }

internal fun boardReturns(from: Int, delta: Offset, threshold: Float): Boolean {
    val (x, y) = delta
    return when (from) {
        0 -> y > maxOf(threshold, abs(x))
        1 -> -y > maxOf(threshold, abs(x))
        2 -> x > maxOf(threshold, abs(y))
        3 -> -x > maxOf(threshold, abs(y))
        else -> false
    }
}

@Composable
internal fun BoardPage(board: WidgetBoard, onClose: () -> Unit) {
    val a = board.a
    val from = remember { a.boardFrom }
    var edit by rememberSaveable { mutableStateOf(from == null || board.editing) }
    if (edit) {
        BoardScreen(board) { if (from == null) onClose() else edit = false }
        return
    }
    fun startEditing() {
        if (a.page == Page.Board && a.overlay == null) {
            board.begin()
            edit = true
        }
    }
    val area = windowArea()
    val placement = remember(board.generation, area) { HomePlacement(false, Page.Board) }
    val scroll = rememberScrollState()
    var dragOffset by remember(area) { mutableStateOf(Offset.Zero) }
    val info by a.info.state.collectAsState()
    val notices by a.notices.state.collectAsState()
    BackHandler(a.page == Page.Board && a.overlay == null && placement.selected >= 0) { placement.clearSelection() }
    // Let children take the gesture first. Never turn a scroll that hits an edge into a page change.
    Box(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(scroll, enabled = scroll.maxValue > 0).heightIn(min = area.height).fillMaxWidth()
        .semantics { onLongClick("配置を編集") { startEditing(); true } }
        .pointerInput(placement, from) {
            val timer = android.os.Handler(android.os.Looper.getMainLooper())
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val background = !down.isConsumed
                val start = scroll.value
                val canReturn = from != null && placement.selected < 0 &&
                    (from != 0 || !scroll.canScrollBackward) && (from != 1 || !scroll.canScrollForward)
                var moved = false
                val hold = Runnable { if (scroll.value == start) startEditing() }
                if (background) timer.postDelayed(hold, viewConfiguration.longPressTimeoutMillis)
                try {
                    while (true) {
                        val change = awaitPointerEvent().changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed || placement.preview != null || scroll.value != start) break
                        val delta = change.position - down.position
                        if (!moved && delta.getDistance() > viewConfiguration.touchSlop) {
                            timer.removeCallbacks(hold)
                            if (!canReturn || !boardReturns(requireNotNull(from), delta, 0f)) break
                            moved = true
                        }
                        if (!change.pressed) {
                            if (!moved && background) placement.clearSelection()
                            if (moved && a.page == Page.Board && a.overlay == null && placement.selected < 0 &&
                                boardReturns(requireNotNull(from), delta, Size.touch.toPx())) onClose()
                            break
                        }
                        if (moved) {
                            dragOffset = boardDragOffset(delta, Size.boardSwipeTravel.toPx())
                            change.consume()
                        }
                    }
                } finally {
                    dragOffset = Offset.Zero
                    timer.removeCallbacks(hold)
                }
            }
        }) {
        Box(Modifier.fillMaxWidth().followBoardDrag(dragOffset, area)) {
            val state by board.model.state.collectAsState()
            if (state.grid?.items?.isEmpty() == true && state.message == null) {
                Column(Modifier.fillMaxWidth().heightIn(min = area.height / 2), verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("時計やアプリのウィジェットを置けます", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FilledTonalButton(onClick = { a.boardAddOnEntry = true; startEditing() }) { Text("ウィジェットを追加") }
                }
            }
            HomeWidgets(placement, board, info.agenda, notices.items.size, scroll = scroll, onAction = a::perform)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BoardScreen(board: WidgetBoard, onClose: () -> Unit) {
    val state by board.model.state.collectAsState()
    var dialog by rememberSaveable(board.a.session) { mutableStateOf<BoardDialog?>(null) }
    var options by rememberSaveable(board.a.session) { mutableStateOf(false) }
    var onOuter by rememberSaveable(board.a.session) { mutableStateOf(board.prefs.getBoolean("one.homeExternalWidgets", false)) }
    LaunchedEffect(board, board.a.page) { if (board.a.page == Page.Board) board.begin() }
    LaunchedEffect(board.a.page, board.a.boardAddOnEntry, state.editing) {
        if (board.a.page == Page.Board && board.a.boardAddOnEntry && state.editing) {
            board.a.boardAddOnEntry = false
            dialog = BoardDialog.Add
        }
    }
    val grid = state.grid
    val cancel = { board.discard(); onClose() }
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val split = maxWidth >= Size.wide
        val left = board.prefs.getBoolean("boardLeft", true)
        val tools = rememberScrollState()
        val controls: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = Space.s, vertical = Space.xxs)) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val actions: @Composable () -> Unit = {
                        TextButton(onClick = cancel) { Text("取消") }
                        if (state.editing) Button(enabled = state.preview == null && !board.host.waiting(), onClick = {
                            if (board.save()) {
                                if (onOuter != board.prefs.getBoolean("one.homeExternalWidgets", false))
                                    board.prefs.edit { putBoolean("one.homeExternalWidgets", onOuter) }
                                onClose()
                            }
                        }) { Text("完了") }
                    }
                    if (LocalDensity.current.fontScale >= 1.5f || maxWidth < Size.inputPaneMinimum) {
                        Column(Modifier.fillMaxWidth()) {
                            Text("ウィジェットを編集", style = MaterialTheme.typography.titleMedium)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically) { actions() }
                        }
                    } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("ウィジェットを編集", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        actions()
                    }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(tools)) {
                    when {
                        board.conflict -> {
                            Text("別の画面で配置が保存されました。以前の下書きが残っています。")
                            TextButton(onClick = { dialog = BoardDialog.Conflict }) { Text("下書きを破棄して編集") }
                        }
                        grid == null -> Text("保存済みの配置を読み込めません。データは変更していません。")
                        state.recovering -> {
                            Text("現在の配置を読み込めないため、前回の配置を表示しています。")
                            Button(onClick = { dialog = BoardDialog.Recover }) { Text("配置を復旧") }
                        }
                        state.editing -> {
                            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                if (state.canUndo) TextButton(onClick = board.model::undo, enabled = state.preview == null) { Text("元に戻す") }
                                FilledTonalButton(enabled = state.preview == null, onClick = { dialog = BoardDialog.Add }) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(Space.xxs), verticalAlignment = Alignment.CenterVertically) {
                                        Text("＋")
                                        Text("追加")
                                    }
                                }
                                TextButton(enabled = state.preview == null, onClick = { options = !options }) { Text(if (options) "設定を閉じる" else "配置設定") }
                            }
                            if (options) FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { dialog = BoardDialog.Columns }) { Text("${grid.columns}列") }
                                TextButton(onClick = { dialog = BoardDialog.Height }) { Text("行高 ${grid.heightDp}dp") }
                            }
                            if (options && grid.items.any { it.key().startsWith("widget:") }) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Text("外画面にも他社製を表示", Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium)
                                    Switch(checked = onOuter, onCheckedChange = { onOuter = it },
                                        modifier = Modifier.semantics { contentDescription = "外画面のウィジェット" })
                                }
                                Text("収まるものをホームに表示します。残りはウィジェット画面で使えます。",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            val tile = state.preview ?: grid.items.getOrNull(state.selected)
                            if (tile != null) Surface(
                                modifier = Modifier.fillMaxWidth().padding(vertical = Space.xxs),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = MaterialTheme.shapes.medium,
                            ) {
                                Column(Modifier.padding(horizontal = Space.s, vertical = Space.xs)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                                        Text(board.label(tile), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                                        Text("${tile.w()} × ${tile.h()}", style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary)
                                    }
                                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        TextButton(enabled = state.preview == null, onClick = { dialog = BoardDialog.Adjust }) { Text("位置・サイズ") }
                                        if (tile.kind() in clockTypes)
                                            TextButton(enabled = state.preview == null, onClick = { dialog = BoardDialog.Clock }) { Text("種類") }
                                        TextButton(enabled = state.preview == null, onClick = board.model::remove) { Text("外す", color = MaterialTheme.colorScheme.error) }
                                    }
                                }
                            }
                            Text(
                                if (tile == null) "長押しで移動、タップで選択"
                                else if (state.preview != null && grid.swapTarget(state.selected, tile) >= 0) "離すと位置を入れ替えます"
                                else if (state.preview != null) "${tile.x()+1}列目　${tile.y()+1}行目"
                                else "中央をドラッグで移動、辺でサイズ変更",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = Space.xxs),
                            )
                        }
                    }
                    InlineMessage(state.message, board.model::clear)
                }
            }
        }
        val scroll = rememberScrollState()
        val canvas: @Composable () -> Unit = {
            if (grid != null) EditorGrid(board, grid, state, scroll) { dialog = BoardDialog.Adjust }
        }
        if (split) {
            val paneWidth = minOf(maxWidth / 2, maxWidth - Size.inputPaneMinimum)
            Row(Modifier.fillMaxSize()) {
                if (left) Box(Modifier.width(paneWidth).padding(horizontal = Space.xs)) { canvas() }
                Box(Modifier.weight(1f).fillMaxHeight()) { controls() }
                if (!left) Box(Modifier.width(paneWidth).padding(horizontal = Space.xs)) { canvas() }
            }
        } else {
            val limit = maxHeight / 2
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) { canvas() }
                Box(Modifier.heightIn(max = limit)) { controls() }
            }
        }
        val dismiss = { dialog = null }
        when (val open = dialog) {
            null -> Unit
            BoardDialog.Add -> AddWidgetSheet(board, split, dismiss)
            BoardDialog.Conflict -> AlertDialog(
                properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
                onDismissRequest = dismiss,
                title = { Text("以前の下書きを破棄しますか？") },
                text = { Text("保存済みの配置を残し、以前の画面で未保存だった変更だけを破棄します。") },
                confirmButton = { TextButton(onClick = { dismiss(); board.discardConflict() }) { Text("破棄") } },
                dismissButton = { TextButton(onClick = dismiss) { Text("取消") } },
            )
            BoardDialog.Recover -> AlertDialog(
                properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
                onDismissRequest = dismiss,
                title = { Text("配置を復旧") },
                text = { Text("最後に読み込めた配置を保存します。") },
                confirmButton = {
                    TextButton(onClick = { dismiss(); if (board.model.recover()) onClose() }) { Text("復旧") }
                },
                dismissButton = { TextButton(onClick = dismiss) { Text("取消") } },
            )
            else -> if (grid != null) BoardChoices(board, grid, state.selected, open, dismiss)
        }
    }
}

@Composable
internal fun WidgetAdjustmentDialog(
    tile: Tile, problem: (Tile) -> String?, commit: (Tile) -> Unit, dismiss: () -> Unit,
) {
    val x = tile.x()
    val y = tile.y()
    val w = tile.w()
    val h = tile.h()
    val actions = linkedMapOf(
        "左へ" to tile.at(x - 1, y, w, h),
        "右へ" to tile.at(x + 1, y, w, h),
        "上へ" to tile.at(x, y - 1, w, h),
        "下へ" to tile.at(x, y + 1, w, h),
        "幅を広げる" to tile.at(x, y, w + 1, h),
        "幅を狭める" to tile.at(x, y, w - 1, h),
        "高くする" to tile.at(x, y, w, h + 1),
        "低くする" to tile.at(x, y, w, h - 1),
    )
    val options = actions.map { (label, candidate) ->
        val reason = problem(candidate)
        ChoiceOption(label, label, reason.orEmpty(), enabled = reason == null)
    }
    var chosen by remember(tile) { mutableStateOf("") }
    ChoiceDialog(
        title = "位置とサイズ", options = options, selectedIds = setOf(chosen), mode = ChoiceMode.Single,
        onSelectionChange = { chosen = it.single() }, onDismissRequest = dismiss,
        confirmEnabled = options.any { it.id == chosen && it.enabled },
        onConfirm = {
            val target = actions[chosen]
            dismiss()
            if (target != null && problem(target) == null) commit(target)
        },
    )
}

@Composable
private fun BoardChoices(board: WidgetBoard, grid: BoardGrid, index: Int, open: BoardDialog, dismiss: () -> Unit) {
    val tile = grid.items.getOrNull(index)
    if (open == BoardDialog.Adjust) {
        if (tile != null) WidgetAdjustmentDialog(
            tile, { board.problem(index, it) }, { board.model.drop(it, board.problem(index, it)) }, dismiss,
        )
        return
    }
    val title: String
    val initial: String
    val options: List<ChoiceOption>
    when (open) {
        BoardDialog.Columns -> {
            title = "列数"
            initial = grid.columns.toString()
            options = (3..6).map { ChoiceOption(it.toString(), "${it}列") }
        }
        BoardDialog.Height -> {
            title = "行の高さ"
            initial = grid.heightDp.toString()
            options = listOf(56, 64, 76, 88, 100, 112).map { ChoiceOption(it.toString(), "${it}dp") }
        }
        BoardDialog.Clock -> {
            title = "時計と日付"
            if (tile == null) return
            initial = tile.kind()
            options = clockTypes.map { (key, name) -> ChoiceOption(key, name) }
        }
        else -> return
    }
    var chosen by rememberSaveable(open) { mutableStateOf(initial) }
    ChoiceDialog(
        title = title, options = options, selectedIds = setOf(chosen), mode = ChoiceMode.Single,
        onSelectionChange = { chosen = it.single() }, onDismissRequest = dismiss,
        confirmEnabled = options.any { it.id == chosen && it.enabled },
        onConfirm = {
            dismiss()
            when (open) {
                BoardDialog.Columns -> board.model.reflow(chosen.toInt(), grid.heightDp, board.host::reflow)
                BoardDialog.Height -> board.model.reflow(grid.columns, chosen.toInt(), board.host::reflow)
                BoardDialog.Clock -> if (tile != null) board.model.drop(Tile(chosen, tile.x(), tile.y(), tile.w(), tile.h()), null)
                else -> Unit
            }
        },
    )
}

private fun ResizeHandle.edges(): Int = when (this) {
    ResizeHandle.TopLeft -> BoardGrid.TOP or BoardGrid.LEFT
    ResizeHandle.Top -> BoardGrid.TOP
    ResizeHandle.TopRight -> BoardGrid.TOP or BoardGrid.RIGHT
    ResizeHandle.Left -> BoardGrid.LEFT
    ResizeHandle.Right -> BoardGrid.RIGHT
    ResizeHandle.BottomLeft -> BoardGrid.BOTTOM or BoardGrid.LEFT
    ResizeHandle.Bottom -> BoardGrid.BOTTOM
    ResizeHandle.BottomRight -> BoardGrid.BOTTOM or BoardGrid.RIGHT
}

@Composable
private fun EditorGrid(board: WidgetBoard, grid: BoardGrid, state: BoardState, scroll: ScrollState, adjust: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val cell = (constraints.maxWidth / grid.columns).coerceAtLeast(1)
        val row = with(density) { grid.heightDp.dp.roundToPx() }
        val gap = with(density) { Space.xs.roundToPx() }
        val viewport = constraints.maxHeight
        SideEffect {
            board.gridWidth = constraints.maxWidth
            board.cell = cell
            board.host.completeAfterLayout()
        }
        LaunchedEffect(state.reveal, row, viewport) {
            val tile = grid.items.getOrNull(state.selected) ?: return@LaunchedEffect
            if (tile.y() * row < scroll.value || (tile.y() + tile.h()) * row > scroll.value + viewport)
                scroll.scrollTo((tile.y() * row - ((viewport - tile.h() * row) / 2).coerceAtLeast(0)).coerceAtLeast(0))
        }
        val depth = maxOf(grid.depth(), state.preview?.let { it.y() + it.h() } ?: 0)
        val rows = (depth + 6).coerceAtMost(BoardGrid.ROWS)
        Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Box(Modifier.fillMaxWidth().pointerInput(board) {
                detectTapGestures(onTap = { board.model.deselect() })
            }) { BoardExtent(rows * row) }
            state.preview?.let { landing ->
                val color = if (board.problem(state.selected, landing) == null)
                    MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                Box(Modifier.absoluteOffset { IntOffset(landing.x() * cell, landing.y() * row) }
                    .size(with(density) { (landing.w() * cell).toDp() }, with(density) { (landing.h() * row).toDp() })
                    .background(color.copy(alpha = .13f), MaterialTheme.shapes.medium)
                    .border(Size.selectionStroke, color, MaterialTheme.shapes.medium))
            }
            grid.items.forEachIndexed { index, start ->
                // Restart every gesture callback together after a committed move or a fold.
                // Reusing only the old key can leave begin() writing to the previous drag state.
                key(grid, index, start, cell, row) {
                    EditorTile(board, grid, state, index, start, cell, row, gap, scroll, viewport, adjust)
                }
            }
        }
    }
}

internal fun widgetScrollDirection(edges: Int, position: Float, viewport: Int, band: Float): Int = when {
    edges != BoardGrid.MOVE && edges and (BoardGrid.TOP or BoardGrid.BOTTOM) == 0 -> 0
    viewport <= 0 -> 0
    position < band -> -1
    position > viewport - band -> 1
    else -> 0
}

@Composable
internal fun EditorTile(
    board: WidgetBoard, grid: BoardGrid, state: BoardState, index: Int, start: Tile,
    cell: Int, row: Int, gap: Int, scroll: ScrollState?, viewport: Int, adjust: () -> Unit,
    home: HomePlacement? = null, tap: (() -> Unit)? = null, scrollBase: Float = 0f,
    liveContent: (@Composable () -> Unit)? = null,
) {
    val density = LocalDensity.current
    val selected = state.selected == index
    val preview = state.preview.takeIf { selected }
    val swapping = state.preview?.let { grid.swapTarget(state.selected, it) == index } == true
    val tile = if (swapping) grid.items[state.selected].let { start.at(it.x(), it.y(), start.w(), start.h()) }
        else preview ?: start
    val status = when {
        !selected -> WidgetStatus.Normal
        preview == null -> WidgetStatus.Selected
        (if (home != null) home.problem(board, grid, index, tile) else board.problem(index, tile)) != null -> WidgetStatus.Unavailable
        else -> WidgetStatus.Dragging
    }
    val name = remember(start.key()) { board.label(start) }
    val axes = remember(start.key()) { board.host.axes(start) }
    var amount by remember { mutableStateOf(Offset.Zero) }
    var edges by remember { mutableIntStateOf(BoardGrid.MOVE) }
    var active by remember { mutableStateOf(false) }
    var grabbedY by remember { mutableFloatStateOf(start.h() * row / 2f) }
    val target = if (active && edges == BoardGrid.MOVE) {
        IntOffset(
            (start.x() * cell + amount.x.roundToInt()).coerceIn(0, (grid.columns - start.w()) * cell),
            (start.y() * row + amount.y.roundToInt()).coerceIn(0, (BoardGrid.ROWS - start.h()) * row),
        )
    } else IntOffset(tile.x() * cell, tile.y() * row)
    val origin by animateIntOffsetAsState(
        target + IntOffset(gap / 2, gap / 2),
        animationSpec = if (active) snap() else dragSpring(), label = "WidgetSnap",
    )
    fun begin(mode: Int, touch: Offset? = null) {
        grabbedY = touch?.y ?: (start.h() * row / 2f)
        if (home == null) board.model.select(index) else home.select(index, start)
        edges = mode
        amount = Offset.Zero
        active = true
    }
    fun candidate() = grid.drag(start, edges, (amount.x / cell).roundToInt(), (amount.y / row).roundToInt())
    fun move(delta: Offset) {
        if (!active) return
        amount += delta
        val next = candidate()
        if (home != null) home.preview = next
        else if (next != board.model.state.value.preview) board.model.preview(next, null)
    }
    fun finish() {
        if (!active) return
        active = false
        val next = candidate()
        if (home == null) board.model.drop(next, board.problem(index, next))
        else home.commit(board, grid, index, next)
    }
    fun cancel() {
        active = false
        if (home == null) board.model.preview(null, null) else home.preview = null
    }
    if (active && scroll != null && viewport > 0) {
        val band = with(density) { Size.touch.toPx() }.coerceAtMost(viewport / 4f)
        val y = start.y() * row + when {
            edges and BoardGrid.TOP != 0 -> 0f
            edges and BoardGrid.BOTTOM != 0 -> start.h() * row.toFloat()
            else -> grabbedY
        } + amount.y
        val direction by remember(scroll, edges, y, viewport, band, scrollBase) {
            derivedStateOf {
                widgetScrollDirection(edges, y + scrollBase - scroll.value, viewport, band)
            }
        }
        val canScroll by remember(scroll, direction) {
            derivedStateOf { if (direction < 0) scroll.canScrollBackward else direction > 0 && scroll.canScrollForward }
        }
        LaunchedEffect(direction, canScroll) {
            if (!canScroll) return@LaunchedEffect
            delay(Duration.short3.toLong())
            while (active) {
                withFrameNanos { }
                // The selected tile owns the pointer. An ordinary scroll mutation can
                // wait for the parent gesture, so apply the consumed delta in this frame.
                val dy = scroll.dispatchRawDelta(with(density) { Space.xxs.toPx() } * direction)
                if (dy == 0f) break
                move(Offset(0f, dy))
            }
        }
    }
    val dimensions = with(density) { DpSize(cell.toDp(), row.toDp()) }
    val compact = with(density) {
        (start.w() * cell - gap).toDp() < Size.widgetMinimum || (start.h() * row - gap).toDp() < Size.widgetMinimum
    }
    val frame = Modifier.absoluteOffset { origin - IntOffset(0, (home?.first ?: 0) * row) }.size(
        with(density) { (tile.w() * cell - gap).coerceAtLeast(1).toDp() },
        with(density) { (tile.h() * row - gap).toDp() },
    )
    if (!state.editing && home == null) {
        Surface(modifier = frame, color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium) {
            Box(contentAlignment = Alignment.Center) { Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        return
    }
    WidgetTile(
        state = WidgetTileState("$name、${tile.x() + 1}列目、${tile.y() + 1}行目、幅${tile.w()}、高さ${tile.h()}", status),
        onSelect = { if (home == null) board.model.select(index) else home.select(index, start) },
        homeTap = tap,
        gridCellSize = dimensions, snappedCell = IntOffset(
            if (edges and BoardGrid.LEFT != 0) tile.x() else tile.x() + tile.w(),
            if (edges and BoardGrid.TOP != 0) tile.y() else tile.y() + tile.h(),
        ),
        // A new HomePlacement can reuse the same tile. Local function references compare
        // equal across captures, so rememberUpdatedState would keep the previous owner.
        onDragStart = { begin(BoardGrid.MOVE, it) }, onDragBy = { move(it) },
        onDragEnd = { finish() }, onDragCancel = { cancel() },
        onResizeRequest = { adjust() }, onResizeStart = { begin(it.edges()) }, onResizeBy = { _, delta -> move(delta) },
        onResizeEnd = { finish() }, onResizeCancel = { cancel() }, gridMode = true,
        modifier = if (home != null && selected) frame.onGloballyPositioned { home.bounds = it.boundsInRoot() } else frame,
        compact = compact, horizontal = axes and 1 != 0, vertical = axes and 2 != 0,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (liveContent != null) liveContent()
            else if (start.key().startsWith("widget:")) {
                WidgetPreview(board, start, start.w() * cell - gap, start.h() * row - gap, name)
            } else {
                val info by board.a.info.state.collectAsState()
                val notices by board.a.notices.state.collectAsState()
                val kind = start.kind()
                val caption = when (kind) {
                    "clock", "bold" -> info.now.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
                    "agenda" -> info.agenda?.title() ?: name
                    else -> name
                }
                BoardPart(kind, caption, info.agenda?.detail(), notices.items.size, info.now,
                    if (kind == "battery") batteryPercent(board.a) else null)
            }
        }
    }
}
