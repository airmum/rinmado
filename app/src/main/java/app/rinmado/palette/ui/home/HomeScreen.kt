@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package app.rinmado.palette

import androidx.core.content.edit

import androidx.activity.compose.BackHandler
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.core.view.WindowCompat
import java.time.format.DateTimeFormatter
import kotlin.math.abs

internal data class LayoutOptions(
    val face: Int, val low: Boolean, val wall: Int, val count: Int, val columns: Int
) {
    constructor(a: PaletteActivity) : this(a.prefs.getInt("face", 0), a.prefs.getBoolean("one.clockLow", false),
        a.prefs.getInt("wall", 3), a.prefs.getInt("suggestionCount", 4), a.prefs.getInt("suggestionColumns", 4))
    fun save(a: PaletteActivity) {
        a.prefs.edit {
            putInt("face", face)
            putBoolean("one.clockLow", low)
            putInt("wall", wall)
            putInt("suggestionCount", count)
            putInt("suggestionColumns", columns)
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
    val paper = layout.wall == 4 && a.page == Page.Home && !a.layer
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
        if (!a.layer) a.notices.refresh(a)
    }
    val visible = a.prefs.getBoolean("statusBarVisible", true)
    val light = colors.surface.luminance() > 0.5f
    LaunchedEffect(paper, visible, light, version) {
        val status = if (!paper) light else runCatching {
            val hints = WallpaperManager.getInstance(a).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.colorHints ?: 0
            hints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
        }.getOrDefault(light)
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
        CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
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
                            Page.Detail -> NoticePage(a, a::back, { a.settings("notifications") }, transform)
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
                Overlay.Edit -> EditHome(a, layout) { draft = it }
                else -> Options(a)
            }
        }
    }
}

// Ignore touches consumed by tiles, the keyboard, scrollable lists and widgets.
private fun Modifier.gestures(a: PaletteActivity, clock: Boolean = false, previewDrag: (Offset) -> Unit) =
    pointerInput(a, clock) {
        detectTapGestures(onTap = { if (clock) a.perform("clock") },
            onDoubleTap = { a.gesture(4) }, onLongPress = { a.overlay = Overlay.Edit })
    }.pointerInput(a) {
        var delta = Offset.Zero
        detectDragGestures(onDragStart = { delta = Offset.Zero; previewDrag(Offset.Zero) },
            onDragEnd = {
                val (x, y) = delta
                if (a.page == Page.Home && a.overlay == null && maxOf(abs(x), abs(y)) > Size.touch.toPx())
                    a.gesture(swipeDirection(delta))
                previewDrag(Offset.Zero)
            }, onDragCancel = { previewDrag(Offset.Zero) }) { _, change ->
            delta += change
            previewDrag(if (a.page == Page.Home && a.overlay == null && a.gestureOpensBoard(swipeDirection(delta)))
                boardDragOffset(delta, Size.boardSwipeTravel.toPx()) else Offset.Zero)
        }
    }

@Composable
private fun ClockHeader(a: PaletteActivity, layout: LayoutOptions, wide: Boolean, previewDrag: (Offset) -> Unit) {
    val info by a.info.state.collectAsState()
    // A wallpaper may be bright at the clock even when its overall colour is dark.
    // Keep padding stable when the idle text shadow replaces the contrast surface.
    val plate = if (layout.wall == 4 && (layout.face != 3 || info.agenda != null)) {
        Modifier.width(IntrinsicSize.Max)
            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (LocalClearWallpaper.current) 0f else Alpha.wallpaperPill),
                MaterialTheme.shapes.large)
            .padding(horizontal = Space.s, vertical = Space.xs)
    } else Modifier.fillMaxWidth()
    Column(Modifier.padding(horizontal = Space.m).then(plate)) {
        if (layout.face != 3) {
            ClockDisplay(ClockDisplayState(info.now.format(DateTimeFormatter.ofPattern("H:mm")),
                if (layout.face == 1) ClockStyle.Bold else ClockStyle.Light, wide, true, true,
                info.now.format(DateTimeFormatter.ofPattern("M月d日")),
                info.now.format(DateTimeFormatter.ofPattern("EEEE", java.util.Locale.JAPAN))),
                Modifier.gestures(a, true, previewDrag).semantics { onClick("時計を開く") { a.perform("clock"); true } })
        }
        info.agenda?.let { item ->
            Row(Modifier.fillMaxWidth().heightIn(min = Size.touch).clickable { a.open(item) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                val colors = MaterialTheme.colorScheme
                when (LocalHomeStyle.current.marker) {
                    Marker.RedDot -> Box(Modifier.size(Space.s).background(SignalRed, androidx.compose.foundation.shape.CircleShape))
                    Marker.Dot -> Box(Modifier.size(Space.s).background(colors.tertiary, androidx.compose.foundation.shape.CircleShape))
                    Marker.Register -> Canvas(Modifier.size(Space.s)) {
                        val side = size.width * .75f
                        val mark = androidx.compose.ui.geometry.Size(side, side)
                        drawRect(colors.tertiaryContainer, androidx.compose.ui.geometry.Offset(side / 3, side / 3), mark)
                        drawRect(colors.primary, size = mark)
                    }
                    Marker.Bar -> Box(Modifier.width(Space.xxs).height(Size.iconSmall).background(colors.tertiary))
                }
                Text(listOf(item.detail().orEmpty(), item.title()).filter { it.isNotBlank() }.joinToString("　"),
                    style = MaterialTheme.typography.titleMedium.overWallpaper(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun HomeScreen(a: PaletteActivity, home: HomeState, layout: LayoutOptions,
                       data: Catalog.Data?, modifier: Modifier, version: Int, preview: Boolean = false) {
    val notices by a.notices.state.collectAsState()
    val info by a.info.state.collectAsState()
    val p = a.prefs
    var boardDrag by remember { mutableStateOf(Offset.Zero) }
    val previewDrag: (Offset) -> Unit = { if (!preview) boardDrag = it }
    val clearKeys = !home.editing && home.mode != AbcKeyboardMode.Fn && p.getBoolean("home.clearKeys", false)
    val left = p.getBoolean("boardLeft", true)
    val area = windowArea()
    val compact = area.height < Size.compactHeight
    val wide = !compact && area.width >= Size.wide && p.getBoolean("pair", true)
    val placement = remember(a.session, wide, area, a.widgets.generation) {
        HomePlacement(externalOnly = !wide)
    }
    BackHandler(!preview && a.page == Page.Home && placement.selected >= 0) { placement.select(-1) }
    LaunchedEffect(home.editing, a.page, a.overlay) { placement.select(-1); boardDrag = Offset.Zero }
    val insets = WindowInsets.safeDrawing
    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(placement) {
        awaitEachGesture {
            val down = awaitFirstDown(false, androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            if (placement.selected >= 0 && !placement.bounds.contains(down.position)) placement.select(-1)
        }
    }.windowInsetsPadding(insets.only(
        WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        val width = minOf(maxWidth / 2, maxWidth - Size.inputPaneMinimum)
        val infoPane: @Composable () -> Unit = {
            val paneScroll = rememberScrollState()
            var viewportTop by remember { mutableStateOf<Float?>(null) }
            Column(Modifier.width(width).fillMaxHeight()
                .onGloballyPositioned { viewportTop = it.positionInRoot().y }
                .semantics { isTraversalGroup = true }.gestures(a, previewDrag = previewDrag)
                .verticalScroll(paneScroll, enabled = paneScroll.maxValue > 0).heightIn(min = maxHeight)
                .padding(horizontal = Space.xs, vertical = Space.l).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(Space.l)) {
                Box { if (!layout.low) ClockHeader(a, layout, true, previewDrag) }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    // Board parts have no plate, even when typing or holding Fn.
                    CompositionLocalProvider(LocalClearWallpaper provides (layout.wall == 4)) {
                        HomeWidgets(placement, a.widgets, data?.event(), notices.items.size, preview,
                            scroll = paneScroll.takeIf { viewportTop != null }, viewportTop = viewportTop, onAction = a::perform)
                    }
                    if (layout.low) ClockHeader(a, layout, true, previewDrag)
                }
            }
        }
        // On a short, wide screen the four key rows and the search band can otherwise
        // consume all the space for matches. Use the measured width after display cutouts.
        val besideKeys = compact && !home.ime && maxWidth >= Size.wide
        val content: @Composable ColumnScope.() -> Unit = {
            // Dispose the inactive side immediately, including its gesture and accessibility targets.
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (home.editing) Results(a, home, false)
                else BoxWithConstraints(Modifier.fillMaxSize().gestures(a, previewDrag = previewDrag)) {
                    val columns = layout.columns.coerceIn(1, (maxWidth / Size.touch).toInt().coerceAtLeast(1))
                    val items = data?.quick().orEmpty().take(layout.count.coerceIn(0, 100))
                    // Large Fn labels grow the key rows. Leave room for two-line app names.
                    val expandedFn = !wide && home.mode == AbcKeyboardMode.Fn && LocalDensity.current.fontScale > 1.3f
                    // An empty scroll range must not intercept home swipes.
                    val homeScroll = rememberScrollState()
                    val top = if (compact || expandedFn) Space.xxs else Space.xl
                    // Apply the minimum to the scroll content, keeping overflow reachable.
                    Column(
                        Modifier.fillMaxWidth().verticalScroll(homeScroll, enabled = homeScroll.maxValue > 0,
                            reverseScrolling = compact && items.size <= columns)
                            .heightIn(min = maxHeight).padding(top = top, bottom = Space.xs),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            if (!wide && !layout.low) ClockHeader(a, layout, false, previewDrag)
                            if (!wide && p.getBoolean("one.homeExternalWidgets", false))
                                HomeWidgets(placement, a.widgets, data?.event(), notices.items.size, preview, onAction = a::perform)
                            if (!wide && layout.low) { Spacer(Modifier.height(Space.xl)); ClockHeader(a, layout, false, previewDrag) }
                        }
                        Column(Modifier.fillMaxWidth()) {
                            if (p.getBoolean("home.showScene", false)) SuggestionChip(onClick = { a.settings("scenes") },
                                colors = if (layout.wall == 4 && !clearKeys) SuggestionChipDefaults.suggestionChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = Alpha.wallpaperPill)
                                ) else SuggestionChipDefaults.suggestionChipColors(),
                                label = { Text(info.scene, style = LocalTextStyle.current.overWallpaper(), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.padding(horizontal = Space.m))
                            if (items.isEmpty() && layout.count > 0) Text("おすすめはまだありません",
                                Modifier.padding(Space.m), style = LocalTextStyle.current.overWallpaper())
                            items.chunked(columns).forEach { row ->
                                Row(Modifier.fillMaxWidth().padding(horizontal = Space.xxs)) {
                                    row.forEach { entry ->
                                        val count = if (p.getBoolean("suggestionBadges", true))
                                            notices.items.count { it.pkg() == entry.icon()?.packageName } else 0
                                        AppTile(AppTileState(entry.title(), count), { a.open(entry) }, Modifier.weight(1f),
                                            { a.options(entry) }, layout.wall == 4, p.getBoolean("suggestionNames", true)) {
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
            val celadon = LocalHomeStyle.current.band == BandStyle.Inset
            val signal = LocalHomeStyle.current.band == BandStyle.Pill
            val dock = if (celadon) MaterialTheme.shapes.extraLarge.copy(
                bottomStart = androidx.compose.foundation.shape.CornerSize(Size.zero),
                bottomEnd = androidx.compose.foundation.shape.CornerSize(Size.zero))
            else androidx.compose.ui.graphics.RectangleShape
            Surface(color = colors.surfaceContainerLow.copy(alpha = if (clearKeys) 0f else 1f), shape = dock) {
                Column(Modifier.windowInsetsPadding(insets.only(WindowInsetsSides.Bottom))) {
                    val band = if (signal) {
                        Modifier.padding(horizontal = Space.xxs, vertical = Space.xs)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(colors.surface.copy(alpha = if (clearKeys) 0f else 1f)).padding(horizontal = Space.xs)
                    } else if (celadon) {
                        Modifier.padding(Space.xs).clip(MaterialTheme.shapes.large)
                            .background(colors.surface.copy(alpha = if (clearKeys) 0f else 1f)).padding(horizontal = Space.xxs)
                    } else {
                        Modifier.background(colors.surface.copy(alpha = if (clearKeys) 0f else 1f)).drawWithContent {
                            drawContent()
                            if (clearKeys) return@drawWithContent
                            val edge = Size.outline.toPx()
                            drawRect(colors.outlineVariant, size = size.copy(height = edge))
                            drawRect(colors.outlineVariant, androidx.compose.ui.geometry.Offset(0f, size.height - edge),
                                size.copy(height = edge))
                            drawRect(colors.primary, size = size.copy(width = Space.xxs.toPx()))
                        }.padding(start = Space.xxs)
                    }
                    Box(Modifier.fillMaxWidth().then(band)) {
                        if (home.editing) Field(a, home)
                        else Row(verticalAlignment = Alignment.CenterVertically) {
                            NoticeBand(a, { a.perform("notices") }, { a.go(Page.Detail) },
                                Modifier.weight(1f).then(modifier), !preview && a.overlay == null, clearBackground = clearKeys)
                            LibraryButton(a)
                            MoreButton(a)
                        }
                    }
                    Keys(a, home, data?.all().orEmpty(), version, clearKeys)
                }
            }
        }
        val sideContent: @Composable () -> Unit = {
            Column(Modifier.width(width).fillMaxHeight().navigationBarsPadding()
                .semantics { isTraversalGroup = true }, content = content)
        }
        CompositionLocalProvider(LocalClearWallpaper provides (clearKeys && layout.wall == 4)) {
            Row(Modifier.fillMaxSize().followBoardDrag(boardDrag)) {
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
