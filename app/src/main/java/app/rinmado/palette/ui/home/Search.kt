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
        ActionIcon("apps", Modifier.size(Size.icon))
    } else if (entry.icon() == null) {
        Text(entry.kind().label, style = MaterialTheme.typography.labelSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    else AndroidView(factory = { ImageView(it) }, modifier = Modifier.fillMaxSize(),
        update = { AppIcons.bind(it, entry.icon()) })
}

@Composable
internal fun LibraryButton(a: PaletteActivity) {
    IconButton(onClick = { a.go(Page.Apps) }, modifier = Modifier.semantics { contentDescription = "アプリ一覧" }) {
        LibraryGlyph()
    }
}

@Composable
private fun LibraryGlyph() {
    val ink = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.size(Size.icon)) {
        val step = size.minDimension / 4f
        for (y in 1..3) for (x in 1..3)
            drawCircle(ink, step / 3f, androidx.compose.ui.geometry.Offset(x * step, y * step))
    }
}

@Composable
internal fun MoreButton(a: PaletteActivity) {
    IconButton(onClick = { a.overlay = Overlay.More }, modifier = Modifier.semantics { contentDescription = "その他" }) {
        Text("⋮", style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
internal fun Field(a: PaletteActivity, home: HomeState) {
    val vm = a.home
    val shown = WindowInsets.isImeVisible
    var raised by remember(home.ime) { mutableStateOf(false) }
    LaunchedEffect(shown, home.ime) {
        if (home.ime && shown) raised = true
        if (home.ime && !shown && raised && a.page == Page.Home && a.overlay == null)
            vm.input(false)
    }
    SearchField(SearchFieldState(home.value, home.ime), { vm.change(it) }, {
        if (a.layer) a.finish() else vm.reset()
    }, { vm.change(TextFieldValue()) }, {
        if (home.value.composition != null || home.value.text.isBlank()) a.say("検索する文字を確定してください")
        else a.overlay = Overlay.Web
    }, { a.go(Page.Apps) }, a::enter, { a.overlay = Overlay.More }, autofocus = a.page == Page.Home,
        webIcon = { Text("↗") }, libraryIcon = { LibraryGlyph() })
}

@Composable
internal fun Keys(a: PaletteActivity, home: HomeState, apps: List<Entry>, version: Int) {
    val p = a.prefs
    val bindings = remember(version, apps) {
        ('A'..'Z').map { it.toString() }.associateWith { p.getString("fn.$it", KeyInput.defaultFn(it)).orEmpty() }
    }
    val assignments = remember(bindings, apps) {
        bindings.filterValues { it.isNotEmpty() }.map { (key, id) ->
            FnAssignment(key, fnLabels[id] ?: apps.find { it.id() == id }?.title() ?: "再設定")
        }
    }
    AnimatedVisibility(!home.ime, enter = expandVertically(motionTween(Duration.medium2, Ease.emphasizedDecelerate)),
        exit = shrinkVertically(motionTween(Duration.short4, Ease.emphasizedAccelerate))) {
        AbcKeyboard(AbcKeyboardState(home.mode, home.shift, p.getInt("home.abcSize.v2", 48) == 56,
            p.getBoolean("keyHaptics", true), !home.ime, if (home.mode == AbcKeyboardMode.Fn) assignments else emptyList(), p.getInt("keyFeel", 1)),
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
    LaunchedEffect(query, home.selection, home.retryEnter) {
        val row = home.selection + if (home.retryEnter) 1 else 0
        if (home.selection == 0) scroll.scrollToItem(0)
        else if (scroll.layoutInfo.visibleItemsInfo.none { it.index == row }) scroll.scrollToItem(row)
    }
    val ready = query.isNotBlank() && !home.busy && home.value.composition == null && home.failure == null
    val sites = if (ready) Destinations.order(a.prefs) else emptyList()
    // Home lays out index zero at the bottom. Read visible rows top to bottom.
    LazyColumn(Modifier.fillMaxWidth().semantics {
        isTraversalGroup = true
        liveRegion = LiveRegionMode.Polite
        if (ready) stateDescription = "端末の候補${home.hits.size}件"
    }, state = scroll, reverseLayout = !layer) {
        if (home.retryEnter) item {
            Text("候補を確認して、もう一度決定してください", Modifier.padding(Space.xs))
        }
        itemsIndexed(home.hits) { i, entry ->
            val alias = entry.alias().orEmpty().takeIf { it.isNotBlank() && it.contains(query, true) }
            val reading = alias ?: if (entry.icon() == null) "" else AppCatalog.key(entry).drop(1).takeUnless { it.equals(entry.title(), true) }.orEmpty()
            val at = reading.indexOf(query, ignoreCase = true)
            ResultRow(ResultRowState(entry.title(), home.selection == i, if (at >= 0) reading else "",
                at, if (at >= 0) at + query.length else 0, alias),
                { if (a.home.state.value == home) a.open(entry) },
                Modifier.semantics { traversalIndex = if (layer) i.toFloat() else -(i + 1f) }, icon = { EntryIcon(entry) })
        }
        if (home.catalogWarning != null) item { Text(home.catalogWarning, Modifier.padding(Space.xs)) }
        if (home.failure != null) item { Text(home.failure, Modifier.padding(Space.m)) }
        if (ready && home.hits.isEmpty() && home.catalogWarning == null) item {
            Column(Modifier.padding(horizontal = Space.m, vertical = Space.xs)) {
                Text(if (sites.isEmpty()) "端末に一致する候補はありません" else "端末に候補なし・決定でWeb検索先を選択",
                    style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { a.learning = query.trim(); a.go(Page.Apps) }) {
                    Text("アプリを選んで、今の入力を読みとして覚える")
                }
            }
        }
        itemsIndexed(sites) { i, id ->
            val site = Destinations.all[id]
            ResultRow(ResultRowState(site.name() + " で検索", false), {
                if (a.home.state.value == home) a.web(query, URI.create(site.link(query)))
            }, Modifier.semantics {
                val index = home.hits.size + i + 1f
                traversalIndex = if (layer) index else -index
            }, icon = { Text(site.tag()) })
        }
    }
}
