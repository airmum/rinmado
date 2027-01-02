package app.rinmado.palette

import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.BatteryManager
import android.os.Process
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.rinmado.palette.BoardGrid.Tile
import app.rinmado.palette.ui.components.ClockDisplay
import app.rinmado.palette.ui.components.ClockDisplayState
import app.rinmado.palette.ui.components.ClockStyle
import app.rinmado.palette.ui.components.InlineMessage
import app.rinmado.palette.ui.components.ComponentPanel
import app.rinmado.palette.ui.components.SurfaceRole
import app.rinmado.palette.ui.components.componentFace
import app.rinmado.palette.ui.components.RinmadoBottomSheet
import app.rinmado.palette.ui.theme.LocalClearWallpaper
import app.rinmado.palette.ui.theme.overWallpaper
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space
import java.text.Collator
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val clockTypes = linkedMapOf("clock" to "デジタル", "bold" to "デジタル（太字）", "analog" to "アナログ", "date" to "日付", "day" to "曜日と日")
private val parts = linkedMapOf(
    "clock" to "デジタル時計", "bold" to "デジタル時計（太字）", "analog" to "アナログ時計",
    "calendar" to "月間カレンダー", "date" to "日付", "day" to "曜日と日", "agenda" to "次の予定", "notices" to "通知",
    "light" to "ライト", "sound" to "着信音", "camera" to "カメラ", "settings" to "設定",
    "battery" to "電池", "volume" to "音量",
)

// The original analog key is also used by older saved grids.
internal fun Tile.kind() = key()
internal fun WidgetBoard.label(tile: Tile): String = when {
    tile.key().startsWith("widget:") -> host.name(tile)
    else -> parts[tile.kind()] ?: clockTypes[tile.kind()]
        ?: a.home.apps.value?.all()?.find { it.id() == tile.key() }?.title() ?: "ウィジェット"
}

// BoardGrid permits sparse placements up to 10,000 rows. A fixed height modifier
// would exceed Compose's packed Constraints range on a high density screen.
@Composable
internal fun BoardExtent(heightPx: Int) {
    Layout(content = {}) { _, limits ->
        layout(limits.minWidth, heightPx.coerceIn(limits.minHeight, limits.maxHeight)) {}
    }
}

internal class HomePlacement(val externalOnly: Boolean, val page: Page = Page.Home) {
    private var selection by mutableStateOf<Pair<Int, Tile>?>(null)
    val selected get() = selection?.first ?: -1
    var preview by mutableStateOf<Tile?>(null)
    var first = 0
    var end = BoardGrid.ROWS
    var bounds = androidx.compose.ui.geometry.Rect.Zero

    fun select(index: Int, tile: Tile) {
        selection = index to tile
        preview = null
    }

    fun clearSelection() {
        selection = null
        preview = null
    }

    fun isSelected(index: Int, tile: Tile?) = tile != null && selection == (index to tile)

    fun problem(board: WidgetBoard, grid: BoardGrid, index: Int, next: Tile): String? {
        val other = grid.items.getOrNull(grid.swapTarget(index, next))
        if (page == Page.Home && next.y() + next.h() > end) return "ホームに収まる範囲で配置してください"
        if (next.y() < first || (externalOnly && other != null && !other.key().startsWith("widget:")))
            return "別の部品が配置されています"
        return board.problem(index, next)
    }

    fun commit(board: WidgetBoard, grid: BoardGrid, index: Int, next: Tile) {
        preview = null
        if (!isSelected(index, grid.items.getOrNull(index)) || board.a.page != page ||
            board.editing || board.host.waiting()) return
        val problem = problem(board, grid, index, next)
        if (problem != null) board.a.say(problem)
        else board.model.placeOnHome(grid, index, next)?.let { expired ->
            // Keep the same tile selected after our own successful placement. A foreign
            // reload cannot transfer selection to a different tile at the same index.
            select(index, next)
            board.host.finishEdit(expired)
        }
    }
}

@Composable
internal fun HomeWidgets(
    placement: HomePlacement,
    board: WidgetBoard,
    agenda: DeviceIndex.Entry? = null,
    count: Int = 0,
    backPreview: Boolean = false,
    scroll: ScrollState? = null,
    viewportTop: Float? = null,
    onAction: (String) -> Unit,
) {
    val externalOnly = placement.externalOnly
    val state by board.model.state.collectAsState()
    val generation = board.generation
    if (!backPreview) LaunchedEffect(board, generation) {
        if (!board.editing && board.model.state.value.message == null) board.model.reload()
    }
    if (state.editing) return
    if (state.message != null) InlineMessage(state.message, board.model::clear)
    val grid = state.grid ?: return
    var adjustment by remember(placement, grid) { mutableStateOf<Int?>(null) }
    // The initial clock occupies the same slot as the home clock. As in the old
    // projection, only suppress that exact default. Moving or resizing it opts in.
    val skip = if (placement.page == Page.Home && grid.items.firstOrNull() == Tile("clock", 0, 0, grid.columns, 2)) 2 else 0
    val candidates = grid.items.withIndex().filter { (_, tile) ->
        tile.y() >= skip && (!externalOnly || tile.key().startsWith("widget:"))
    }
    if (candidates.isEmpty()) return
    val first = if (externalOnly) remember(grid, skip) { grid.coverStart(skip) } else skip
    val info by board.a.info.state.collectAsState()
    val now = info.now
    val density = LocalDensity.current
    val row = with(density) { grid.heightDp.dp.roundToPx() }
    var scrollBase by remember(grid, row, first, viewportTop) { mutableFloatStateOf(Float.NaN) }
    val tracked = if (scroll != null && viewportTop != null) Modifier.onGloballyPositioned {
        scrollBase = it.positionInRoot().y + scroll.value - viewportTop - first * row
    } else Modifier
    BoxWithConstraints(Modifier.fillMaxWidth().then(tracked)) {
        val cell = (constraints.maxWidth / grid.columns).coerceAtLeast(1)
        val gap = with(density) { Space.xs.roundToPx() }
        val end = if (placement.page == Page.Home && constraints.hasBoundedHeight)
            (first + constraints.maxHeight / row.coerceAtLeast(1)).coerceAtMost(BoardGrid.ROWS) else BoardGrid.ROWS
        val tiles = candidates.filter { (_, tile) -> tile.y() + tile.h() <= end }
        val selectedIndex = tiles.firstOrNull { placement.isSelected(it.index, it.value) }?.index ?: -1
        if (!backPreview) SideEffect {
            placement.first = first
            placement.end = end
            if (placement.selected >= 0 && selectedIndex < 0) placement.clearSelection()
            if (!board.editing && board.a.page == placement.page) board.cell = cell
        }
        if (tiles.isEmpty()) return@BoxWithConstraints
        val last = tiles.maxOf { it.value.y() + it.value.h() }
        val homeState = state.copy(selected = selectedIndex, preview = placement.preview.takeIf { selectedIndex >= 0 })
        val previewEnd = homeState.preview?.let { it.y() + it.h() + 1 }
        val extent = if (scroll != null && previewEnd != null)
            maxOf(last, previewEnd).coerceAtMost(BoardGrid.ROWS) else last
        BoardExtent((extent - first) * row)
        tiles.forEach { (index, t) ->
            val kind = t.kind()
            val selected = selectedIndex == index
            // A reload replaces the grid even if every tile compares equal.
            // Reset captured drag callbacks together with the observed snapshot.
            key(grid, index, t, cell, row, generation) {
                val tap: () -> Unit = {
                    if (selected) placement.clearSelection()
                    else if (!kind.startsWith("widget:")) {
                        val action = when (kind) {
                            "date", "day", "calendar" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)
                            "battery" -> Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
                            else -> null
                        }
                        when {
                            kind == "clock" || kind == "bold" || kind == "analog" -> board.a.perform("clock")
                            kind == "agenda" && agenda == null -> board.warn("次の予定はありません")
                            kind == "agenda" && agenda?.id() != board.a.info.state.value.agenda?.id() -> board.warn("予定が変わりました")
                            action == null -> onAction(kind)
                            else -> board.a.launch(action)
                        }
                    }
                }
                val base = if (viewportTop == null) -first * row.toFloat() else scrollBase
                EditorTile(board, grid, homeState, index, t, cell, row, gap,
                    scroll.takeIf { base.isFinite() && !backPreview }, scroll?.viewportSize ?: 0, { if (!backPreview) adjustment = index },
                    home = placement, tap = tap, scrollBase = base) {
                    if (kind.startsWith("widget:")) {
                        val w = (t.w() * cell - gap).coerceAtLeast(1)
                        val h = t.h() * row - gap
                        // Detach the live child on hold. Only the persisted size reaches the provider.
                        // A predictive destination must not replace the live host view or its size.
                        if (backPreview) Text(board.label(t), style = MaterialTheme.typography.labelMedium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        else if (selected) WidgetPreview(board, t, w, h, board.label(t))
                        else {
                            val view = remember { board.host.view(t, w, h, false) }
                            if (view != null) AndroidView(
                                factory = { WidgetSlot(it).apply { mount(view) } },
                                onRelease = { it.removeAllViews() },
                                modifier = Modifier.fillMaxSize().clip(MaterialTheme.shapes.medium))
                            else Text("提供元とサイズを確認", style = MaterialTheme.typography.labelMedium,
                                textAlign = TextAlign.Center)
                        }
                    } else {
                        val caption = when (kind) {
                            "clock", "bold" -> now.format(DateTimeFormatter.ofPattern("HH:mm"))
                            "date" -> now.format(DateTimeFormatter.ofPattern("M月d日", Locale.JAPAN))
                            "day" -> now.format(DateTimeFormatter.ofPattern("d日 E", Locale.JAPAN))
                            "agenda" -> agenda?.title() ?: "次の予定はありません"
                            "notices" -> "通知"
                            else -> board.label(t)
                        }
                        BoardPart(kind, caption, agenda?.detail(), count, now,
                            if (kind == "battery") batteryPercent(board.a) else null)
                    }
                }
            }
        }
        val index = adjustment
        val tile = index?.let { grid.items.getOrNull(it) }
        if (index != null && tile != null && placement.isSelected(index, tile) && !backPreview) {
            WidgetAdjustmentDialog(tile, { placement.problem(board, grid, index, it) },
                { placement.commit(board, grid, index, it) }, { adjustment = null })
        }
    }
}

@Composable
internal fun BoardPart(kind: String, caption: String, detail: String?, count: Int,
                       now: java.time.ZonedDateTime, battery: Int? = null) {
    val wallpaperContrast = app.rinmado.palette.ui.theme.LocalWallpaperContrast.current
    val wallpaperInk = wallpaperContrast.ink
    val wallpaperEdge = wallpaperContrast.edge

    when (kind) {
        "analog" -> { AnalogPart(now, Modifier.padding(Space.xxs)); return }
        "calendar" -> { CalendarPart(now, Modifier.padding(Space.xxs)); return }
        "battery" -> { BatteryPart(battery, Modifier.padding(Space.xxs)); return }
        "date", "day" -> { DatePart(now, Modifier.padding(Space.xxs), weekday = kind == "day"); return }
    }
    Column(Modifier.padding(Space.xxs), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        if (kind == "clock" || kind == "bold") {
            ClockDisplay(ClockDisplayState(caption,
                if (kind == "bold") ClockStyle.Bold else ClockStyle.Light, informationPane = true), tile = true)
            return@Column
        }
        when (kind) {
            "agenda" -> if (!detail.isNullOrBlank()) Text(detail, maxLines = 1,
                style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.primary).overWallpaper(),
                overflow = TextOverflow.Ellipsis)
            "notices" -> Badge(Modifier.clearAndSetSemantics { contentDescription = "${count}件" }) {
                Text(count.toString())
            }
            else -> if (LocalClearWallpaper.current) Box {
                ActionIcon(kind, Modifier.offset(y = Size.outline).size(Size.icon), wallpaperEdge)
                ActionIcon(kind, Modifier.size(Size.icon), wallpaperInk)
            } else ActionIcon(kind, Modifier.size(Size.icon))
        }
        Text(caption, maxLines = if (kind == "agenda") 2 else 1, textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis, style = (if (kind == "agenda")
                MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium).overWallpaper())
    }
}

internal fun batteryPercent(context: android.content.Context): Int? =
    runCatching { context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) }
        .getOrNull()?.takeIf { it in 0..100 }

// A new Compose node may be created before the old one is released. Only move the
// activity-local child between our own slots, and only in the committed factory.
private class WidgetSlot(context: android.content.Context, private val preview: Boolean) : FrameLayout(context) {
    constructor(context: android.content.Context) : this(context, false)

    override fun dispatchTouchEvent(event: MotionEvent) = !preview && super.dispatchTouchEvent(event)

    fun mount(child: View) {
        (child.parent as? WidgetSlot)?.removeView(child)
        if (child.parent == null) addView(child, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }
}

/** A draft must never launch a RemoteViews action or publish a temporary size. */
@Composable
internal fun WidgetPreview(board: WidgetBoard, tile: Tile, width: Int, height: Int, fallback: String) {
    val generation = board.generation
    key(generation, tile.key(), width, height) {
        val view = remember { board.host.view(tile, width, height, true) }
        if (view == null) {
            Text(fallback, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        } else {
            AndroidView(
                factory = { context ->
                    WidgetSlot(context, true).apply {
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        mount(view)
                    }
                },
                onRelease = { it.removeAllViews() },
                modifier = Modifier.fillMaxSize().clip(MaterialTheme.shapes.medium),
            )
        }
    }
}

private data class Provider(val info: AppWidgetProviderInfo, val title: String, val app: String)

@Composable
private fun ProviderPicker(board: WidgetBoard, onSelect: (AppWidgetProviderInfo) -> Unit) {
    val pm = board.a.packageManager
    var error by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val density = LocalDensity.current.density
    val providers by produceState<List<Provider>?>(null, board) {
        value = try {
            withContext(Dispatchers.IO) {
                board.host.manager.getInstalledProvidersForProfile(Process.myUserHandle())
                    .filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }
                    .mapNotNull { info ->
                        try {
                            val pkg = info.provider.packageName
                            val app = try {
                                pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0)).loadLabel(pm).toString()
                            } catch (_: PackageManager.NameNotFoundException) { pkg }
                            Provider(info, info.loadLabel(pm) ?: pkg, app)
                        } catch (_: RuntimeException) { null }
                    }.sortedWith(compareBy(Collator.getInstance()) { provider: Provider -> provider.app + provider.title })
            }
        } catch (_: RuntimeException) { error = true; emptyList() }
    }
    when {
        error -> Text("提供元を取得できませんでした", Modifier.padding(Space.m))
        providers == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
        providers.isNullOrEmpty() -> Text("利用できるウィジェットがありません", Modifier.padding(Space.m))
        else -> Column {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, label = { Text("名前で検索") },
                singleLine = true, modifier = Modifier.fillMaxWidth().padding(Space.xs),
            )
            val filtered = providers.orEmpty().filter {
                it.app.contains(query.trim(), true) || it.title.contains(query.trim(), true)
            }
            if (filtered.isEmpty()) Text("一致するウィジェットがありません", Modifier.padding(Space.m))
            LazyColumn {
                items(filtered, key = { it.info.provider.flattenToString() }) { item ->
                    val dpi = board.a.resources.displayMetrics.densityDpi
                    val image by produceState<Drawable?>(null, item.info, dpi) {
                        value = withContext(Dispatchers.IO) {
                            try { item.info.loadPreviewImage(board.a, dpi) ?: item.info.loadIcon(board.a, dpi) }
                            catch (_: RuntimeException) { null }
                        }
                    }
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        headlineContent = { Text(item.title) },
                        supportingContent = {
                            val size = with(item.info) {
                                if (targetCellWidth > 0 && targetCellHeight > 0) "$targetCellWidth × $targetCellHeight"
                                else "${(minWidth / density).roundToInt()} × ${(minHeight / density).roundToInt()}dp"
                            }
                            val mode = if (item.info.resizeMode == AppWidgetProviderInfo.RESIZE_NONE) "固定" else "伸縮可"
                            Text("${item.app} · $size · $mode")
                        },
                        leadingContent = {
                            ComponentPanel(role = SurfaceRole.Floating) {
                                AndroidView(
                                    factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
                                    update = { it.setImageDrawable(image) },
                                    modifier = Modifier.size(Size.settingRow).padding(Space.xxs),
                                )
                            }
                        },
                        trailingContent = { Text("追加", color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge) },
                        modifier = Modifier.padding(horizontal = Space.xs, vertical = Space.xxs)
                            .componentFace(SurfaceRole.Group)
                            .clickable(role = Role.Button) { onSelect(item.info) },
                    )
                }
            }
        }
    }
}

internal data class BuiltinSize(val columns: Int, val rows: Int)

internal fun builtinDefaultSize(kind: String, columns: Int): BuiltinSize {
    val width = when (kind) {
        "calendar" -> 4
        "clock", "bold", "agenda", "analog", "battery" -> 2
        else -> 1
    }
    val height = when (kind) {
        "calendar" -> 3
        "analog" -> 2
        else -> 1
    }
    return BuiltinSize(minOf(columns, width), height)
}

private val builtinGroups = linkedMapOf(
    "時計と日付" to listOf("analog", "clock", "calendar", "bold", "date", "day"),
    "情報" to listOf("agenda", "battery", "notices"),
    "端末操作" to listOf("light", "sound", "volume", "camera", "settings"),
)

@Composable
internal fun BuiltinCatalog(columns: Int, onSelect: (String, BuiltinSize) -> Unit) {
    val sampleTime = remember { java.time.ZonedDateTime.parse("2026-12-22T07:42:00+09:00") }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(Size.widgetCatalogColumn * LocalDensity.current.fontScale.coerceIn(1f, 1.35f)),
        contentPadding = PaddingValues(horizontal = Space.s, vertical = Space.xs),
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        builtinGroups.forEach { (title, kinds) ->
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(title, Modifier.padding(vertical = Space.xs).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            items(kinds, key = { it }, span = { GridItemSpan(if (it == "calendar") maxLineSpan else 1) }) { kind ->
                val size = builtinDefaultSize(kind, columns)
                val caption = when (kind) {
                    "clock", "bold" -> "07:42"
                    "agenda" -> "打ち合わせ"
                    "date" -> "12月22日"
                    "day" -> "22日 火"
                    else -> parts.getValue(kind)
                }
                ComponentPanel(Modifier.fillMaxWidth().componentFace(SurfaceRole.Group)
                    .clickable(role = Role.Button) { onSelect(kind, size) }, role = SurfaceRole.Group) {
                    Column(Modifier.padding(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                        ComponentPanel(
                            modifier = Modifier.fillMaxWidth().height(if (kind == "calendar") Size.widgetPreviewTall + Space.l else Size.widgetPreviewHeight),
                            role = SurfaceRole.Content,
                        ) {
                            Box(Modifier.fillMaxSize().padding(Space.xxs).clearAndSetSemantics {},
                                contentAlignment = Alignment.Center) {
                                BoardPart(kind, caption, if (kind == "agenda") "10:00" else null,
                                    3, sampleTime, 72)
                            }
                        }
                        Row(Modifier.fillMaxWidth().heightIn(min = Size.touch), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Space.xxs)) {
                            Column(Modifier.weight(1f)) {
                                Text(parts.getValue(kind), style = MaterialTheme.typography.titleSmall)
                                Text("${size.columns}列 × ${size.rows}行", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("＋", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddWidgetSheet(board: WidgetBoard, split: Boolean, dismiss: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var addError by remember { mutableStateOf(false) }
    RinmadoBottomSheet(
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        onDismissRequest = dismiss, isTwoPane = split, boardLeft = board.prefs.getBoolean("boardLeft", true),
    ) {
        Text("ウィジェットを追加", Modifier.padding(horizontal = Space.m), style = MaterialTheme.typography.titleLarge)
        PrimaryTabRow(selectedTabIndex = tab) {
            listOf("Rinmado", "他社製").forEachIndexed { index, title ->
                Tab(tab == index, onClick = { tab = index }, text = { Text(title) })
            }
        }
        if (tab == 0) {
            if (addError) Text("配置できる空きがありません。配置を調整してください。",
                Modifier.padding(horizontal = Space.m, vertical = Space.xs), color = MaterialTheme.colorScheme.error)
            BuiltinCatalog(board.data?.columns ?: 4) { kind, size ->
                // Keep the catalog visible if no vacant region exists.
                if (board.add(kind, size.columns, size.rows)) dismiss()
                else addError = true
            }
        } else ProviderPicker(board) { dismiss(); board.host.begin(it) }
    }
}
