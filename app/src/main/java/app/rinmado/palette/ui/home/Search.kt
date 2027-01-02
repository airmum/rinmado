@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package app.rinmado.palette

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.*
import app.rinmado.palette.DeviceIndex.Entry
import app.rinmado.palette.ui.components.*
import app.rinmado.palette.ui.theme.*
import android.widget.ImageView
import androidx.compose.ui.text.input.TextFieldValue
import java.net.URI

@Composable
internal fun EntryIcon(entry: Entry) {
    if (entry.icon() == null && entry.kind() == DeviceIndex.Kind.APP) {
        val tint = if (LocalClearWallpaper.current) LocalWallpaperContrast.current.ink else MaterialTheme.colorScheme.primary
        ActionIcon("apps", Modifier.size(Size.icon), tint)
    } else if (entry.icon() == null) {
        Text(entry.kind().label, style = MaterialTheme.typography.labelSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    else {
        val style = LocalIconStyle.current
        val spec = style.spec(entry.icon())
        var pixels by remember { mutableIntStateOf(0) }
        val sizing = if (spec == null) Modifier else Modifier.onSizeChanged { pixels = minOf(it.width, it.height) }
        AndroidView(factory = { ImageView(it) }, modifier = Modifier.fillMaxSize().then(sizing),
            update = {
                // Rebind after catalog invalidation even if the entry itself is unchanged.
                if (style.epoch == IconStyle.generation.intValue && (spec == null || pixels > 0))
                    AppIcons.bind(it, entry.icon(), spec, pixels)
            })
    }
}

@Composable
internal fun LibraryButton(a: PaletteActivity) {
    ComponentIconAction("アプリ一覧", { a.go(Page.Apps) }) {
        LibraryGlyph()
    }
}

@Composable
private fun LibraryGlyph() {
    val wallpaperContrast = app.rinmado.palette.ui.theme.LocalWallpaperContrast.current
    val wallpaperInk = wallpaperContrast.ink
    val wallpaperEdge = wallpaperContrast.edge

    val bare = LocalClearWallpaper.current
    val ink = if (bare) wallpaperInk else MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.size(Size.icon)) {
        val step = size.minDimension / 4f
        for (y in 1..3) for (x in 1..3) {
            val center = androidx.compose.ui.geometry.Offset(x * step, y * step)
            if (bare) drawCircle(wallpaperEdge, step / 3f + Size.outline.toPx(), center)
            drawCircle(ink, step / 3f, center)
        }
    }
}

@Composable
internal fun HomeSettingsButton(a: PaletteActivity) {
    val wallpaperContrast = app.rinmado.palette.ui.theme.LocalWallpaperContrast.current
    val wallpaperInk = wallpaperContrast.ink
    val wallpaperEdge = wallpaperContrast.edge

    val bare = LocalClearWallpaper.current
    val ink = if (bare) wallpaperInk else MaterialTheme.colorScheme.onSurface
    Box(
        Modifier.size(Size.touch).combinedClickable(
            role = androidx.compose.ui.semantics.Role.Button,
            onClickLabel = "設定",
            onLongClickLabel = "ホームの操作",
            onLongClick = { a.moreIncludesLibrary = false; a.overlay = Overlay.More },
            onClick = { a.settings() },
        ).semantics { contentDescription = "設定" },
        contentAlignment = Alignment.Center,
    ) {
        if (bare) ActionIcon("settings", Modifier.size(Size.icon + Size.outline * 2), wallpaperEdge)
        ActionIcon("settings", Modifier.size(Size.icon), ink)
    }
}

private const val IME_START_GRACE_MS = 1500L

@Composable
internal fun Field(a: PaletteActivity, home: HomeState, inputOnly: Boolean = false) {
    val vm = a.home
    val shown = WindowInsets.isImeVisible
    var raised by remember(home.ime) { mutableStateOf(false) }
    val requestingIme = home.ime && a.page == Page.Home && a.overlay == null
    val composing = home.value.composition != null
    val view = LocalView.current
    DisposableEffect(view, shown, requestingIme, composing) {
        val restore = Runnable {
            if (a.page == Page.Home && a.overlay == null && vm.state.value.ime)
                vm.input(false)
        }
        if (requestingIme) {
            // A disabled IME can ignore show(). Never interrupt an active conversion.
            when {
                shown -> raised = true
                raised -> view.post(restore)
                !composing -> view.postDelayed(restore, IME_START_GRACE_MS)
            }
        }
        onDispose { view.removeCallbacks(restore) }
    }
    SearchField(SearchFieldState(home.value, home.ime), { vm.change(it) }, {
        if (a.layer) a.finish() else vm.reset()
    }, { vm.change(TextFieldValue()) }, {
        a.chooseWeb(home.value.text)
    }, { a.go(Page.Apps) }, a::enter, { hidden -> a.moreIncludesLibrary = hidden; a.overlay = Overlay.More }, autofocus = requestingIme, inputOnly = inputOnly,
        webIcon = { Icon(androidx.compose.ui.res.painterResource(R.drawable.search_external), null) }, libraryIcon = { LibraryGlyph() })
}

@Composable
internal fun Keys(a: PaletteActivity, home: HomeState, apps: List<Entry>, version: Int, clearKeys: Boolean = false) {
    val p = a.prefs
    val bindings = remember(version, apps) {
        ('A'..'Z').map { it.toString() }.associateWith { p.getString("fn.$it", KeyInput.defaultFn(it)).orEmpty() }
    }
    val assignments = remember(bindings, apps) {
        bindings.filterValues { it.isNotEmpty() }.map { (key, id) ->
            FnAssignment(key, fnLabels[id] ?: apps.find { it.id() == id }?.title() ?: "再設定")
        }
    }
    val sites = if (home.completeMiss) Destinations.order(p) else emptyList()
    val primaryWeb = if (!WebRequest.isLinkInput(home.value.text)) sites.firstOrNull()?.let { Destinations.all[it].name() } else null
    AnimatedVisibility(!home.ime, enter = expandVertically(motionTween(Duration.medium2, Ease.emphasizedDecelerate)),
        exit = shrinkVertically(motionTween(Duration.short4, Ease.emphasizedAccelerate))) {
        AbcKeyboard(AbcKeyboardState(home.mode, home.shift, p.getInt("home.abcSize.v2", 48) == 56,
            p.getBoolean("keyHaptics", true), !home.ime, if (home.mode == AbcKeyboardMode.Fn) assignments else emptyList(), p.getInt("keyFeel", 1),
            clearKeys = clearKeys,
            enterAction = when {
                !home.committed -> EnterAction.Idle
                home.busy -> EnterAction.Pending
                home.ready && home.selected?.kind() == DeviceIndex.Kind.DORMANT_APP -> EnterAction.AppInfo
                home.ready && home.selected != null -> EnterAction.Open
                primaryWeb != null -> EnterAction.SearchWeb
                home.completeMiss && (sites.isNotEmpty() || WebRequest.directLink(home.value.text) != null) -> EnterAction.ChooseWeb
                else -> EnterAction.Unavailable
            }, webProvider = primaryWeb),
            a.home::type, { a.home.keyboard(it) }, { a.home.keyboard(home.mode, it) },
            { a.home.type("") }, a::enter, { a.home.input(true) },
            { key -> a.home.keyboard(AbcKeyboardMode.Letters); a.perform(bindings[key].orEmpty()) },
            { key -> a.fnKey = key; a.overlay = Overlay.Fn }) { assignment ->
            val app = apps.find { it.id() == bindings[assignment.key] }
            if (app != null) EntryIcon(app)
            else ActionIcon(bindings[assignment.key].orEmpty(), Modifier.size(Size.iconSmall))
        }
    }
}

@Composable
internal fun Results(a: PaletteActivity, home: HomeState, layer: Boolean) {
    val query = home.value.text
    val scroll = rememberLazyListState()
    LaunchedEffect(query, home.selection, home.hits.firstOrNull()?.id()) {
        val row = home.selection
        if (home.selection == 0) scroll.scrollToItem(0)
        else if (scroll.layoutInfo.visibleItemsInfo.none { it.index == row }) scroll.scrollToItem(row)
    }
    // Keep local matches nearest the keyboard. The explicit Web button remains available.
    val sites = if (home.completeMiss) Destinations.order(a.prefs) else emptyList()
    val directWeb = sites.firstOrNull()?.takeUnless { WebRequest.isLinkInput(query) }
    val offerVisible = a.page == Page.Home && a.overlay == null
    SideEffect { if (offerVisible) a.presentWebProvider(home, directWeb) }
    var waiting by remember(query, home.busy) { mutableStateOf(false) }
    LaunchedEffect(query, home.busy) {
        if (home.busy) {
            kotlinx.coroutines.delay(Duration.short3.toLong())
            waiting = true
        }
    }
    // Keep the first usable result nearest the keyboard on both search surfaces.
    LazyColumn(Modifier.fillMaxWidth().then(if (layer) Modifier else Modifier.fillMaxHeight()).semantics {
        isTraversalGroup = true
        liveRegion = LiveRegionMode.Polite
        if (home.ready && home.catalogWarning == null) stateDescription = "端末の候補${home.hits.size}件"
    }, state = scroll, reverseLayout = true, verticalArrangement = Arrangement.spacedBy(Space.xxs, Alignment.Bottom)) {
        itemsIndexed(home.hits, key = { _, entry -> entry.id() }) { i, entry ->
            val alias = entry.alias().orEmpty().takeIf { it.isNotBlank() && it.contains(query, true) }
            val reading = alias ?: if (entry.icon() == null) "" else AppCatalog.key(entry).drop(1).takeUnless { it.equals(entry.title(), true) }.orEmpty()
            val at = reading.indexOf(query, ignoreCase = true)
            ResultRow(ResultRowState(entry.title(), home.ready && home.selection == i, if (at >= 0) reading else "",
                at, if (at >= 0) at + query.length else 0, alias, enabled = home.ready,
                retry = home.retryEnter,
                actionLabel = if (entry.kind() == DeviceIndex.Kind.DORMANT_APP) "情報" else "開く",
                detail = when (entry.kind()) {
                    DeviceIndex.Kind.SETTING, DeviceIndex.Kind.DORMANT_APP, DeviceIndex.Kind.SHORTCUT -> entry.detail()
                    else -> ""
                }),
                { if (a.page == Page.Home && a.overlay == null && a.home.state.value === home && home.ready) a.openSearchResult(entry, query) },
                Modifier.semantics { traversalIndex = -(i + 1f) }, icon = { EntryIcon(entry) })
        }
        if (waiting && home.committed) item {
            Text(if (home.hits.isEmpty()) "検索中…" else "更新中…", Modifier.padding(Space.xs))
        }
        val warning = home.failure ?: home.catalogWarning
        if (warning != null && query.isNotBlank() && !home.busy) item {
            val retry = if (home.hits.isEmpty()) "候補を確認できるまで決定は使えません。再試行" else "再試行"
            TextButton(onClick = { a.home.reload() }) { Text("$warning　$retry") }
        }
        itemsIndexed(sites, key = { _, id -> "web:$id" }) { i, id ->
            val site = Destinations.all[id]
            ResultRow(ResultRowState(site.name() + " で検索", selected = id == directWeb,
                retry = id == directWeb && home.retryEnter, actionLabel = "検索"), {
                if (a.home.state.value === home && a.page == Page.Home && a.overlay == null) a.web(query, URI.create(site.link(query)))
            }, Modifier.semantics {
                val index = home.hits.size + i + 1f
                traversalIndex = -index
            }, icon = { Text(site.tag()) })
        }
        if (home.completeMiss) item {
            Column(Modifier.padding(horizontal = Space.m, vertical = Space.xs)) {
                val prompt = if (home.retryEnter) "再度決定" else "決定"
                val label = when {
                    directWeb != null -> "端末に候補なし・$prompt で先頭の検索先へ"
                    WebRequest.directLink(query) != null -> "端末に候補なし・$prompt でリンクを確認"
                    sites.isNotEmpty() -> "端末に候補なし・$prompt でWeb検索先を選択"
                    else -> "端末に一致する候補はありません"
                }
                Text(label,
                    style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { a.learning = query.trim(); a.go(Page.Apps) }) {
                    Text("アプリを選んで、今の入力を読みとして覚える")
                }
            }
        }
    }
}
