@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package app.rinmado.palette

import androidx.core.content.edit

import androidx.activity.compose.BackHandler
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.*
import app.rinmado.palette.DeviceIndex.Entry
import app.rinmado.palette.ui.components.*
import app.rinmado.palette.ui.theme.*
import android.app.WallpaperManager
import android.app.WallpaperColors
import android.os.Handler
import android.os.Looper
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.core.view.WindowCompat
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class LayoutOptions(
    val face: Int, val low: Boolean, val wall: Int, val count: Int, val columns: Int, val calendar: Boolean = false
) {
    constructor(a: PaletteActivity) : this(a.prefs.getInt("face", 0), a.prefs.getBoolean("one.clockLow", false),
        a.prefs.getInt("wall", 3), a.prefs.getInt("suggestionCount", 4), a.prefs.getInt("suggestionColumns", 4),
        a.prefs.getBoolean(HOME_CALENDAR, false))
    fun save(a: PaletteActivity) {
        a.prefs.edit {
            putInt("face", face)
            putBoolean("one.clockLow", low)
            putInt("wall", wall)
            putInt("suggestionCount", count)
            putInt("suggestionColumns", columns)
            putBoolean(HOME_CALENDAR, calendar)
        }
        a.changed()
    }
}

@Composable
internal fun RinmadoApp(a: PaletteActivity, version: Int) {
    val data by a.home.apps.collectAsState()
    val apps = data?.all().orEmpty()
    val home by a.home.state.collectAsState()
    val left = a.prefs.getBoolean("boardLeft", true)
    val colors = MaterialTheme.colorScheme
    val savedLayout = remember(a.session, version) { LayoutOptions(a) }
    // A system back or a new intent can close the sheet without its Cancel button.
    var draft by remember(a.session, a.overlay == Overlay.Edit) { mutableStateOf<LayoutOptions?>(null) }
    val layout = draft ?: savedLayout
    val paper = layout.wall == 4 && (a.page == Page.Home || a.page == Page.Detail) && !a.layer
    LaunchedEffect(data, version) {
        val id = data?.scene() ?: "default"
        val scene = a.model.habits.scenes().find { it.id() == id } ?: Habits.DEFAULT_SCENE
        val reason = data?.sceneReason() ?: "通常"
        val order = when (a.prefs.getInt("habitMode", 0)) {
            1 -> "最近使った順"
            4 -> "名前順"
            else -> "よく開く順"
        }
        a.info.update(sceneChip(scene, reason, order), data?.event())
    }
    val visible = a.prefs.getBoolean("statusBarVisible", true)
    val light = colors.surface.luminance() > 0.5f
    // Query only for the wallpaper surface. The platform callback updates on a real
    // wallpaper change, without performing a binder read on the first key's frame.
    val wallpaperDarkText by produceState<Boolean?>(null, a, paper) {
        value = null
        if (!paper) return@produceState
        val manager = runCatching { WallpaperManager.getInstance(a.applicationContext) }.getOrNull()
            ?: return@produceState
        var changed = false
        var accepting = true
        val listener = WallpaperManager.OnColorsChangedListener { updated, which ->
            if (accepting && which and WallpaperManager.FLAG_SYSTEM != 0) {
                changed = true
                value = updated?.colorHints?.let { it and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0 }
            }
        }
        val registered = runCatching { manager.addOnColorsChangedListener(listener, Handler(Looper.getMainLooper())) }.isSuccess
        try {
            val initial = withContext(Dispatchers.IO) {
                runCatching { manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.colorHints
                    ?.let { it and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0 } }.getOrNull()
            }
            if (!changed) value = initial
            kotlinx.coroutines.awaitCancellation()
        } finally {
            accepting = false
            if (registered) runCatching { manager.removeOnColorsChangedListener(listener) }
        }
    }
    LaunchedEffect(paper, visible, light, version, wallpaperDarkText) {
        val status = if (!paper) light else wallpaperDarkText ?: false
        WindowCompat.getInsetsController(a.window, a.window.decorView).apply {
            isAppearanceLightStatusBars = status
            isAppearanceLightNavigationBars = light
            val bars = androidx.core.view.WindowInsetsCompat.Type.statusBars()
            if (visible || a.layer) show(bars) else hide(bars)
        }
    }
    BackHandler(enabled = a.overlay != null) { a.back() }
    val returnHome = a.page != Page.Home || (!a.layer && home.editing)
    val fnActive = a.page == Page.Home && home.mode == AbcKeyboardMode.Fn
    BackHandler(enabled = fnActive && a.overlay == null) { a.back() }
    Box(Modifier.fillMaxSize().onPreviewKeyEvent { a.handleHomeKey(it.nativeKeyEvent) }.then(when {
        a.layer && a.page == Page.Home -> Modifier
        paper -> Modifier.background(Brush.verticalGradient(
            0f to colors.scrim.copy(alpha = Alpha.scrim), 0.4f to colors.scrim.copy(alpha = 0f)))
        else -> Modifier.background(colors.surface)
    })) {
        CompositionLocalProvider(LocalWallpaperContrast provides wallpaperContrast(wallpaperDarkText),
            LocalContentColor provides colors.onSurface,
            LocalIconStyle provides currentIconStyle(a.prefs, version)) {
            PredictivePage(returnHome && !fnActive && a.overlay == null, a::back, destination = {
                if (a.page == Page.Board && a.boardReturnToSettings)
                    SettingsScreen(a, apps, a.group, {}, {}, preview = true)
                else if (a.layer) SearchLayer(a, HomeState(), apps, version, preview = true)
                else HomeScreen(a, if (a.learning.isNotEmpty()) home else HomeState(),
                    layout, data, Modifier, version, preview = true)
            }) {
                SharedTransitionLayout {
                    var lastBoardDirection by remember { mutableStateOf<Int?>(null) }
                    SideEffect { if (a.page == Page.Board) lastBoardDirection = a.boardFrom }
                    AnimatedContent(a.page, transitionSpec = {
                        val enteringBoard = initialState == Page.Home && targetState == Page.Board
                        val leavingBoard = initialState == Page.Board && targetState == Page.Home
                        val direction = if (enteringBoard) a.boardFrom else if (leavingBoard) lastBoardDirection else null
                        if (direction != null && direction in 0..3) {
                            val towardPositive = direction == 0 || direction == 2
                            val enterMotion = motionTween<IntOffset>(Duration.medium2, Ease.emphasizedDecelerate)
                            val exitMotion = motionTween<IntOffset>(Duration.short4, Ease.emphasizedAccelerate)
                            if (enteringBoard) {
                                val slide = if (direction == 0 || direction == 1)
                                    slideInVertically(enterMotion) { if (towardPositive) it else -it }
                                else slideInHorizontally(enterMotion) { if (towardPositive) it else -it }
                                slide togetherWith fadeOut(motionTween(Duration.short3, Ease.standard))
                            } else {
                                val slide = if (direction == 0 || direction == 1)
                                    slideOutVertically(exitMotion) { if (towardPositive) it else -it }
                                else slideOutHorizontally(exitMotion) { if (towardPositive) it else -it }
                                fadeIn(motionTween(Duration.short3, Ease.standard)) togetherWith slide
                            }
                        } else if (targetState == Page.Apps) {
                            slideInVertically(motionTween(Duration.medium2, Ease.emphasizedDecelerate)) { it } togetherWith
                                fadeOut(motionTween(Duration.short3, Ease.standard))
                        } else if (initialState == Page.Apps) {
                            fadeIn(motionTween(Duration.short3, Ease.standard)) togetherWith
                                slideOutVertically(motionTween(Duration.short4, Ease.emphasizedAccelerate)) { it }
                        } else fadeIn(motionTween(Duration.medium3, Ease.emphasizedDecelerate)) togetherWith
                            fadeOut(motionTween(Duration.short4, Ease.standard))
                    }, label = "画面") { target ->
                        val transform = if (target == Page.Home || target == Page.Detail)
                            Modifier.sharedBounds(rememberSharedContentState("notice"), this,
                                boundsTransform = { _, _ -> motionTween(Duration.medium3, Ease.emphasizedDecelerate) })
                            else Modifier
                        when (target) {
                            Page.Home -> if (a.layer) SearchLayer(a, home, apps, version)
                                else HomeScreen(a, home, layout, data, transform, version)
                            Page.Apps -> Library(a, apps)
                            Page.Board -> BoardPage(a.widgets, a::closeBoard)
                            Page.Detail -> NoticePage(a, a::back, { a.settings("notifications") }, transform) {
                                HomeScreen(a, HomeState(), layout, data, Modifier, version, preview = true)
                            }
                            Page.Settings -> SettingsScreen(a, apps, a.group, a::back, { a.go(Page.Board) })
                        }
                    }
                }
            }
            InlineMessage(a.message, { if (a.message?.id == it) a.message = null },
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(Space.m))
            when (a.overlay) {
                Overlay.Notices -> NoticeSheet(a, left, { a.overlay = null }, { a.settings("notifications") })
                Overlay.Torch -> SettingsConfirm("ライトを使う",
                    "背面ライトの操作にカメラ権限を使います。撮影はしません。許可した後にもう一度ライトを押してください。",
                    "許可を確認", { a.overlay = null }) {
                    a.requestPermissions(arrayOf(android.Manifest.permission.CAMERA), QuickControls.CAMERA)
                }
                Overlay.Fn -> SettingsFnDialog(a, apps, a.fnKey) { a.overlay = null }
                Overlay.Edit -> EditHome(a, layout, layout != savedLayout) { draft = it }
                else -> Options(a)
            }
        }
    }
}

// Ignore touches consumed by tiles, the keyboard, scrollable lists and widgets.
@Composable
private fun Modifier.gestures(a: PaletteActivity, clock: Boolean = false, previewDrag: (Offset) -> Unit): Modifier {
    val geometry = windowArea()
    val onPreviewDrag by rememberUpdatedState(previewDrag)
    return pointerInput(a, clock, geometry) {
        detectTapGestures(onTap = { if (clock) a.perform("clock") },
            onDoubleTap = { a.gesture(4) }, onLongPress = { a.overlay = Overlay.Edit })
    }.pointerInput(a, geometry) {
        var delta = Offset.Zero
        detectDragGestures(onDragStart = { delta = Offset.Zero; onPreviewDrag(Offset.Zero) },
            onDragEnd = {
                val (x, y) = delta
                if (a.page == Page.Home && a.overlay == null && maxOf(abs(x), abs(y)) > Size.touch.toPx())
                    a.gesture(swipeDirection(delta))
                onPreviewDrag(Offset.Zero)
            }, onDragCancel = { onPreviewDrag(Offset.Zero) }) { _, change ->
            delta += change
            onPreviewDrag(if (a.page == Page.Home && a.overlay == null && a.gestureOpensBoard(swipeDirection(delta)))
                boardDragOffset(delta, Size.boardSwipeTravel.toPx()) else Offset.Zero)
        }
    }
}

@Composable
private fun ClockHeader(a: PaletteActivity, layout: LayoutOptions, wide: Boolean, previewDrag: (Offset) -> Unit,
                        available: androidx.compose.ui.unit.Dp) {
    val info by a.info.state.collectAsState()
    val instruments = layout.face == ANALOG_HOME_FACE || layout.calendar
    val clockAction = Modifier.gestures(a, true, previewDrag)
        .semantics { onClick("時計を開く") { a.perform("clock"); true } }
    val plate = if (!instruments && layout.wall == 4 && (layout.face != 3 || info.agenda != null)) {
        Modifier.width(IntrinsicSize.Max)
            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (LocalClearWallpaper.current) 0f else Alpha.wallpaperPill),
                MaterialTheme.shapes.large)
            .padding(horizontal = Space.s, vertical = Space.xs)
    } else Modifier.fillMaxWidth()
    Column(Modifier.heightIn(max = available).padding(horizontal = Space.m).then(plate)) {
        if (instruments) {
            val calendarAction = Modifier.clickable(onClickLabel = "カレンダーを開く") {
                a.launch(android.content.Intent(android.content.Intent.ACTION_MAIN)
                    .addCategory(android.content.Intent.CATEGORY_APP_CALENDAR))
            }
            CompositionLocalProvider(LocalClearWallpaper provides (layout.wall == 4)) {
                HomeInstruments(info.now, layout.face, layout.calendar,
                    Modifier.heightIn(max = (available - if (info.agenda != null && available >= Size.touch * 2)
                        Size.touch else Size.zero).coerceAtLeast(Size.zero)),
                    clockModifier = clockAction, calendarModifier = calendarAction)
            }
        } else if (layout.face != 3) {
            ClockDisplay(ClockDisplayState(info.now.format(DateTimeFormatter.ofPattern("H:mm")),
                if (layout.face == 1) ClockStyle.Bold else ClockStyle.Light, wide, true, true,
                info.now.format(DateTimeFormatter.ofPattern("M月d日")),
                info.now.format(DateTimeFormatter.ofPattern("EEEE", java.util.Locale.JAPAN))),
                clockAction)
        }
        info.agenda?.let { item ->
            Row(Modifier.fillMaxWidth().heightIn(min = Size.touch).clickable { a.open(item) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                val colors = MaterialTheme.colorScheme
                val photo = LocalClearWallpaper.current
                val contrast = LocalWallpaperContrast.current
                when (LocalHomeStyle.current.marker) {
                    Marker.RedDot -> Box(Modifier.size(Space.s).background(if (photo) contrast.ink else SignalRed, androidx.compose.foundation.shape.CircleShape))
                    Marker.Register -> Canvas(Modifier.size(Space.s)) {
                        val side = size.width * .75f
                        val mark = androidx.compose.ui.geometry.Size(side, side)
                        drawRect(if (photo) contrast.edge else colors.tertiaryContainer, androidx.compose.ui.geometry.Offset(side / 3, side / 3), mark)
                        drawRect(if (photo) contrast.ink else colors.primary, size = mark)
                    }
                    Marker.Bar -> Box(Modifier.width(Space.xxs).height(Size.iconSmall).background(if (photo) contrast.ink else colors.tertiary))
                }
                Text(listOf(item.detail().orEmpty(), item.title()).filter { it.isNotBlank() }.joinToString("　"),
                    style = MaterialTheme.typography.titleMedium.overWallpaper(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

internal fun homeHeaderBudget(layout: LayoutOptions, agenda: Boolean, font: Float,
                              available: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp {
    val body = when {
        layout.calendar -> Size.widgetPreviewTall * font
        layout.face == ANALOG_HOME_FACE -> Size.clockDial
        layout.face != 3 -> Size.clockDial * font
        else -> Size.zero
    }
    return minOf(available, body + if (agenda) Size.touch else Size.zero)
}

@Composable
internal fun HomeScreen(a: PaletteActivity, home: HomeState, layout: LayoutOptions,
                       data: Catalog.Data?, modifier: Modifier, version: Int, preview: Boolean = false) {
    val notices = a.notices.state.collectAsState()
    val info = a.info.state.collectAsState()
    // The home layout depends on counts and agenda presence, not the notification
    // strip's progress or the clock's current minute.
    val noticeCount by remember(notices) { derivedStateOf(structuralEqualityPolicy()) { notices.value.items.size } }
    val badgeCounts by remember(notices) {
        derivedStateOf(structuralEqualityPolicy()) { notices.value.items.groupingBy { it.pkg() }.eachCount() }
    }
    val hasAgenda by remember(info) { derivedStateOf(structuralEqualityPolicy()) { info.value.agenda != null } }
    val sceneLabel by remember(info) { derivedStateOf(structuralEqualityPolicy()) { info.value.scene } }
    val p = a.prefs
    val area = windowArea()
    val boardGestureEnabled = !preview && !home.editing && a.overlay == null && a.page == Page.Home
    var boardDrag by remember(area, a.session, boardGestureEnabled) { mutableStateOf(Offset.Zero) }
    val previewDrag: (Offset) -> Unit = { if (boardGestureEnabled) boardDrag = it }
    val clearKeys = !home.editing && home.mode != AbcKeyboardMode.Fn && p.getBoolean("home.clearKeys", false)
    val left = p.getBoolean("boardLeft", true)
    val compact = area.height < Size.compactHeight
    val wide = pairedHome(area, p.getBoolean("pair", true))
    val placement = remember(a.session, wide, area, a.widgets.generation) {
        HomePlacement(externalOnly = !wide)
    }
    BackHandler(!preview && a.page == Page.Home && placement.selected >= 0) { placement.clearSelection() }
    LaunchedEffect(home.editing, a.page, a.overlay) { placement.clearSelection(); boardDrag = Offset.Zero }
    val insets = dockInsets()
    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(placement) {
        awaitEachGesture {
            val down = awaitFirstDown(false, androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            if (placement.selected >= 0 && !placement.bounds.contains(down.position)) placement.clearSelection()
        }
    }.windowInsetsPadding(insets.only(
        WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        val width = companionPaneWidth(maxWidth)
        val infoPane: @Composable () -> Unit = {
            BoxWithConstraints(Modifier.width(width).fillMaxHeight()
                .semantics { isTraversalGroup = true }.gestures(a, previewDrag = previewDrag)
                .padding(horizontal = Space.xs, vertical = Space.l).windowInsetsPadding(insets.only(WindowInsetsSides.Bottom))) {
                val font = LocalDensity.current.fontScale.coerceAtLeast(1f)
                val clockHeight = homeHeaderBudget(layout, hasAgenda, font, maxHeight)
                val boardHeight = (maxHeight - clockHeight - Space.xs).coerceAtLeast(Size.zero)
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    if (!layout.low) ClockHeader(a, layout, true, previewDrag, clockHeight)
                    CompositionLocalProvider(LocalClearWallpaper provides (layout.wall == 4)) {
                        Box(Modifier.fillMaxWidth().heightIn(max = boardHeight)) {
                            HomeWidgets(placement, a.widgets, data?.event(), noticeCount, preview, onAction = a::perform)
                        }
                    }
                    if (layout.low) ClockHeader(a, layout, true, previewDrag, clockHeight)
                }
            }
        }
        // On a short, wide screen the four key rows and the search band can otherwise
        // consume all the space for matches. Use the measured width after display cutouts.
        val besideKeys = resultsBesideKeys(area, maxWidth, home.ime)
        val content: @Composable ColumnScope.() -> Unit = {
            // Dispose the inactive side immediately, including its gesture and accessibility targets.
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (home.editing) Results(a, home, false)
                else BoxWithConstraints(Modifier.fillMaxSize().gestures(a, previewDrag = previewDrag)) {
                    val columns = layout.columns.coerceIn(1, (maxWidth / Size.touch).toInt().coerceAtLeast(1))
                    val items = data?.quick().orEmpty().take(layout.count.coerceIn(0, 100))
                    val expandedFn = !wide && home.mode == AbcKeyboardMode.Fn && LocalDensity.current.fontScale > 1.3f
                    val top = if (compact || expandedFn) Space.xxs else Space.xl
                    val font = LocalDensity.current.fontScale.coerceAtLeast(1f)
                    val names = p.getBoolean("suggestionNames", true)
                    val labelHeight = with(LocalDensity.current) { MaterialTheme.typography.labelMedium.lineHeight.toDp() }
                    val rowHeight = Size.appIcon + Space.xs * 2 + if (names) labelHeight * 2 + Space.xxs else Size.zero
                    val height = (maxHeight - top - Space.xs).coerceAtLeast(Size.zero)
                    val wantsScene = p.getBoolean("home.showScene", false)
                    val sceneHeight = if (wantsScene && height >= rowHeight + Size.touch * 2) Size.touch else Size.zero
                    val minimumInfo = if (!wide) homeHeaderBudget(layout, hasAgenda, font,
                        (height - (if (layout.count > 0) rowHeight else Size.zero) - sceneHeight).coerceAtLeast(Size.zero)) else Size.zero
                    val rows = ((height - sceneHeight - minimumInfo) / rowHeight).toInt().coerceAtLeast(0)
                    Column(Modifier.fillMaxSize().padding(top = top, bottom = Space.xs)) {
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                            if (!wide) {
                                val clockHeight = homeHeaderBudget(layout, hasAgenda, font, maxHeight)
                                val widgetHeight = (maxHeight - clockHeight).coerceAtLeast(Size.zero)
                                Column(Modifier.fillMaxSize(),
                                    verticalArrangement = if (layout.low) Arrangement.Bottom else Arrangement.Top) {
                                    if (!layout.low) ClockHeader(a, layout, false, previewDrag, clockHeight)
                                    if (p.getBoolean("one.homeExternalWidgets", false) && widgetHeight > Size.zero)
                                        Box(Modifier.fillMaxWidth().heightIn(max = widgetHeight)) {
                                            HomeWidgets(placement, a.widgets, data?.event(), noticeCount, preview, onAction = a::perform)
                                        }
                                    if (layout.low) ClockHeader(a, layout, false, previewDrag, clockHeight)
                                }
                            }
                        }
                        Column(Modifier.fillMaxWidth()) {
                            if (sceneHeight > Size.zero) SuggestionChip(onClick = { a.settings("scenes") },
                                colors = if (layout.wall == 4 && !clearKeys) SuggestionChipDefaults.suggestionChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = Alpha.wallpaperPill)
                                ) else SuggestionChipDefaults.suggestionChipColors(),
                                label = { Text(sceneLabel, style = LocalTextStyle.current.overWallpaper(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.padding(horizontal = Space.m).heightIn(max = sceneHeight))
                            if (items.isEmpty() && layout.count > 0 && rows > 0) Text("おすすめはまだありません",
                                Modifier.padding(Space.m), style = LocalTextStyle.current.overWallpaper())
                            items.take(rows * columns).chunked(columns).forEach { row ->
                                Row(Modifier.fillMaxWidth().padding(horizontal = Space.xxs)) {
                                    row.forEach { entry ->
                                        val count = if (p.getBoolean("suggestionBadges", true))
                                            entry.icon()?.packageName?.let(badgeCounts::get) ?: 0 else 0
                                        AppTile(AppTileState(entry.title(), count), { a.open(entry) }, Modifier.weight(1f),
                                            { a.options(entry) }, layout.wall == 4, names) {
                                            EntryIcon(entry)
                                        }
                                    }
                                    if (row.size < columns) Spacer(Modifier.weight((columns - row.size).toFloat()))
                                }
                            }
                        }
                    }
                }
            }
        }
        val input: @Composable () -> Unit = {
            val colors = MaterialTheme.colorScheme
            Surface(color = colors.surfaceContainerLow.copy(alpha = if (clearKeys) 0f else 1f),
                shape = androidx.compose.ui.graphics.RectangleShape) {
                Column(Modifier.windowInsetsPadding(insets.only(WindowInsetsSides.Bottom))) {
                    CommandBand(clearKeys) {
                        if (home.editing) Field(a, home)
                        else Row(verticalAlignment = Alignment.CenterVertically) {
                            NoticeBand(a, { a.perform("notices") }, { a.go(Page.Detail) },
                                Modifier.weight(1f).then(modifier), !preview && a.overlay == null, clearBackground = clearKeys)
                            LibraryButton(a)
                            HomeSettingsButton(a)
                        }
                    }
                    Keys(a, home, data?.all().orEmpty(), version, clearKeys)
                }
            }
        }
        val sideContent: @Composable () -> Unit = {
            Column(Modifier.width(width).fillMaxHeight().windowInsetsPadding(insets.only(WindowInsetsSides.Bottom))
                .semantics { isTraversalGroup = true }, content = content)
        }
        CompositionLocalProvider(LocalClearWallpaper provides (clearKeys && layout.wall == 4)) {
            Row(Modifier.fillMaxSize().followBoardDrag(boardDrag, area, boardGestureEnabled)) {
                if (wide && left) infoPane()
                if (besideKeys && left) sideContent()
                Column(Modifier.weight(1f).fillMaxHeight().semantics { isTraversalGroup = true },
                    verticalArrangement = Arrangement.Bottom) {
                    if (!besideKeys) content()
                    input()
                }
                if (besideKeys && !left) sideContent()
                if (wide && !left) infoPane()
            }
        }
    }
}
