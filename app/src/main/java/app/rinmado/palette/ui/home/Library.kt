@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)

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
import android.content.Intent
import androidx.core.net.toUri
import android.provider.Settings
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import kotlin.math.abs
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import kotlinx.coroutines.launch
import java.net.URI

internal fun PaletteActivity.options(entry: Entry) {
    selectedApp = entry
    overlay = Overlay.Options
}

internal class LibrarySearch(entries: List<Entry>) {
    private data class Indexed(val entry: Entry, val name: String, val alias: String, val reading: String)
    private val indexed = entries.map {
        Indexed(it, Match.normalized(it.title()), Match.normalized(it.alias()), AppCatalog.key(it).drop(1))
    }

    fun filter(key: String, counts: Map<String, Int>): List<Entry> =
        indexed.filter { it.name.contains(key) || it.alias.contains(key) || it.reading.contains(key, true) }
            .sortedWith(compareBy<Indexed> { it.name != key }.thenByDescending { counts[it.entry.id()] ?: 0 })
            .map { it.entry }
}

@Composable
internal fun Library(a: PaletteActivity, apps: List<Entry>) {
    var query by rememberSaveable { mutableStateOf("") }
    var filtering by rememberSaveable { mutableStateOf(false) }
    var indexOpen by remember { mutableStateOf(false) }
    val key = remember(query) { Match.normalized(query) }
    val rows = if (key.isBlank()) apps else {
        // The unfiltered drawer has no use for the search keys or usage counts.
        val search = remember(apps) { LibrarySearch(apps) }
        val counts = remember(apps, a.revision) {
            if (a.prefs.getBoolean("rememberLaunches", true))
                apps.associate { it.id() to a.prefs.getInt("usage:" + it.id(), 0) }
            else emptyMap()
        }
        remember(search, key, counts) { search.filter(key, counts) }
    }
    fun leave() {
        if (a.page != Page.Apps || a.overlay != null) return
        if (filtering) {
            filtering = false
            query = ""
        } else a.back()
    }
    fun options(e: Entry) {
        if (a.page == Page.Apps && a.overlay == null) a.options(e)
    }
    val badgeCounts = if (a.prefs.getBoolean("libraryBadges", false)) {
        val notices = a.notices.state.collectAsState()
        val counts by remember(notices) { derivedStateOf(structuralEqualityPolicy()) {
            notices.value.items.groupingBy { it.pkg() }.eachCount()
        } }
        counts
    } else emptyMap()
    fun choose(e: Entry) {
        // The outgoing drawer remains composed during the transition home.
        if (a.page != Page.Apps || a.overlay != null) return
        if (a.learning.isEmpty()) a.open(e)
        else {
            val alias = (e.alias().orEmpty().split(" ") + a.learning).filter { it.isNotBlank() }.distinct().joinToString(" ")
            a.alias(e, alias)
            a.learning = ""
            a.go(Page.Home)
            a.say("${e.title()} の読みを覚えました")
        }
    }
    val width = windowArea().width.value.toInt()
    val prefix = if (width >= Size.wide.value) "inner" else "outer"
    val mode = a.prefs.getInt(prefix + "Library", AppLayout.AUTO)
    val count = a.prefs.getInt(prefix + "Columns", 0)
    val columns = if (mode == AppLayout.LIST) 1 else if (count == 0)
        AppLayout.libraryColumns(mode, a.prefs.getInt(prefix + "Density", 1), width - Size.touch.value.toInt(), LocalDensity.current.fontScale)
        else count.coerceIn(1, ((width - Size.touch.value) / Size.appIconLarge.value).toInt().coerceAtLeast(1))
    // Keep a letter and its icons inside the same lazy item, including variable-height labels.
    val initials = remember(rows, query) {
        if (query.isNotBlank()) return@remember List(rows.size) { "" }
        rows.map { AppReadings.section(AppCatalog.key(it)).uppercase().replace("その他", "#") }
    }
    val sections = remember(initials, columns) {
        buildMap<String, Int> {
            initials.forEachIndexed { i, letter -> if (letter !in this) put(letter, i / columns) }
        }
    }
    val lines = remember(rows, columns, initials) {
        rows.chunked(columns).mapIndexed { index, chunk ->
            val start = index * columns
            val first = initials[start]
            val last = initials[start + chunk.lastIndex]
            val label = when {
                first != last -> "$first–$last"
                start > 0 && initials[start - 1] == first -> ""
                else -> first
            }
            label to chunk
        }
    }
    val grid = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(query) {
        if (lines.isNotEmpty() && (grid.firstVisibleItemIndex != 0 || grid.firstVisibleItemScrollOffset != 0))
            grid.scrollToItem(0)
    }
    LaunchedEffect(filtering) { if (filtering) focus.requestFocus() }
    BackHandler(enabled = a.page == Page.Apps && filtering && a.overlay == null) { leave() }
    var offset by remember { mutableFloatStateOf(0f) }
    val slide by animateFloatAsState(offset, if (offset > 0f) snap() else dragSpring(), label = "drawer pull")
    val motion = rememberMotionScale()
    Column(Modifier.fillMaxSize().safeDrawingPadding().graphicsLayer {
        translationY = if (motion > 0f) slide else 0f
    }) {
        Column(Modifier.fillMaxWidth().pointerInput(a) {
            detectVerticalDragGestures(
                onDragCancel = { offset = 0f },
                onDragEnd = { if (offset >= Size.touch.toPx()) leave(); offset = 0f },
            ) { change, delta -> change.consume(); offset = (offset + delta).coerceAtLeast(0f) }
        }) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(top = Space.xs)
                .width(Size.cardIcon).height(Space.xxs).background(MaterialTheme.colorScheme.outlineVariant,
                    MaterialTheme.shapes.extraSmall))
            Row(Modifier.padding(Space.xs), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = ::leave, modifier = Modifier.semantics { contentDescription = "戻る" }) {
                    Text("←", style = MaterialTheme.typography.titleLarge)
                }
                if (filtering) {
                    OutlinedTextField(query, { query = it }, Modifier.weight(1f).focusRequester(focus),
                        singleLine = true, label = { Text("アプリを検索") })
                    IconButton(onClick = ::leave,
                        modifier = Modifier.semantics { contentDescription = "検索を閉じる" }) { Text("×") }
                } else {
                    Text("アプリ一覧", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { filtering = true }) { Text("検索") }
                }
            }
            HorizontalDivider()
        }
        if (a.learning.isNotBlank()) Text("「${a.learning}」で開くアプリを選択", Modifier.padding(Space.m))
        if (rows.isEmpty()) Text("該当するアプリはありません", Modifier.padding(Space.m))
        LazyColumn(Modifier.fillMaxSize().pointerInput(grid, filtering) {
            // Decide at the start of the swipe. Returning to row zero never dismisses in mid-scroll.
            awaitEachGesture {
                val down = awaitFirstDown(false, PointerEventPass.Initial)
                if (grid.canScrollBackward || grid.isScrollInProgress) return@awaitEachGesture
                var pulling = false
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed) break
                        if (!change.pressed) {
                            if (pulling) {
                                change.consume()
                                if (offset >= Size.touch.toPx()) leave()
                            }
                            break
                        }
                        val delta = change.position - down.position
                        if (!pulling) {
                            if (delta.getDistance() < viewConfiguration.touchSlop) continue
                            if (delta.y <= abs(delta.x) || a.overlay != null) break
                            pulling = true
                        }
                        change.consume()
                        // Positions are relative to the translated list.
                        offset = (offset + change.position.y - change.previousPosition.y).coerceAtLeast(0f)
                    }
                } finally { offset = 0f }
            }
        }, state = grid, contentPadding = PaddingValues(vertical = Space.xs)) {
            items(lines, key = { it.second.first().id() }) { (letter, chunk) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    chunk.forEach { e ->
                        val badge = e.icon()?.packageName?.let(badgeCounts::get) ?: 0
                        if (columns == 1) Row(
                            Modifier.weight(1f).heightIn(min = Size.touch)
                                .combinedClickable(onClick = { choose(e) }, onLongClick = { options(e) })
                                .padding(horizontal = Space.m, vertical = Space.xs),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                            Box(Modifier.size(Size.appIcon)) { EntryIcon(e) }
                            Text(e.title(), Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (badge > 0) Badge(Modifier.clearAndSetSemantics { contentDescription = "通知${badge}件" }) {
                                Text(badge.toString())
                            }
                        } else AppTile(AppTileState(e.title(), badgeCount = badge), { choose(e) }, Modifier.weight(1f),
                            onLongClick = { options(e) }) { EntryIcon(e) }
                    }
                    if (chunk.size < columns) Spacer(Modifier.weight((columns - chunk.size).toFloat()))
                    if (letter.isEmpty()) Spacer(Modifier.width(Size.touch))
                    else TextButton(onClick = { indexOpen = true }, modifier = Modifier.size(Size.touch)
                        .semantics { contentDescription = "$letter、索引を開く" },
                        contentPadding = PaddingValues(Size.zero)) {
                        Text(if (LocalDensity.current.fontScale > 1.3f) letter.take(1) else letter,
                            style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }
        }
    }
    if (indexOpen) AlertDialog(
        onDismissRequest = { indexOpen = false }, properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text("頭文字へ移動") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                sections.entries.chunked(4).forEach { group ->
                    Row { group.forEach { (letter, index) ->
                        TextButton(onClick = {
                            indexOpen = false
                            scope.launch { grid.scrollToItem(index) }
                        }, modifier = Modifier.size(Size.touch), contentPadding = PaddingValues(Size.zero)) { Text(letter) }
                    } }
                }
            }
        }, confirmButton = { TextButton({ indexOpen = false }) { Text("閉じる") } })

}

@Composable
internal fun Options(a: PaletteActivity) {
    val menu = a.overlay ?: return
    val app = a.selectedApp
    val iconStyle = LocalIconStyle.current
    var pickingIcon by remember(app, menu) { mutableStateOf(false) }
    if (pickingIcon && app != null) {
        IconResourcePicker(app, iconStyle, { pickingIcon = false }) { choice ->
            iconStyle.change(app.icon(), choice).save(a)
            pickingIcon = false
            a.overlay = null
        }
        return
    }
    val dismiss = { a.overlay = null }
    val home by a.home.state.collectAsState()
    val query = remember(menu) { home.value.text }
    val secure = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)
    if (menu == Overlay.Alias && app != null) {
        var alias by remember(app) { mutableStateOf(app.alias().orEmpty()) }
        AlertDialog(onDismissRequest = dismiss, properties = secure, title = { Text("検索用の別名") },
            text = { OutlinedTextField(alias, { alias = it }, label = { Text(app.title()) }) },
            confirmButton = { TextButton(onClick = { a.alias(app, alias); dismiss() }) { Text("保存") } },
            dismissButton = { TextButton(onClick = dismiss) { Text("取消") } })
        return
    }
    if (menu == Overlay.Forget && app != null) {
        SettingsConfirm("学習を消去", "「${app.title()}」と同じパッケージの起動履歴、回数、短い検索語を消去します。別名、固定・除外、通知の設定は残ります。元に戻せません。",
            "消去", dismiss) {
            a.home.forgetPackage(app.icon().packageName) { ok ->
                RecommendedWidget.refresh(a.applicationContext)
                if (!a.isDestroyed) {
                    a.changed()
                    a.say(if (ok) "アプリの学習を消去しました" else "学習を保存先から消去できませんでした")
                }
            }
        }
        return
    }
    val choices = linkedMapOf<String, () -> Unit>()
    val title = when (menu) {
        Overlay.More -> {
            if (a.layer || a.moreIncludesLibrary) choices["アプリ一覧"] = { a.go(Page.Apps) }
            if (home.ime) choices["専用ABC"] = { a.home.input(false) }
            else if (a.layer) choices["端末キーボード"] = { a.home.input(true) }
            if (!a.layer) {
                choices["通知一覧"] = { a.perform("notices") }
                choices["Android の通知パネル"] = { a.gesturePanel() }
                choices["ホームを編集"] = { a.overlay = Overlay.Edit }
                choices["ウィジェット"] = { a.go(Page.Board) }
                choices["設定"] = { a.settings() }
            }
            "その他"
        }
        Overlay.Options -> {
            if (app == null) return
            choices["開く"] = { a.open(app) }
            listOf("おすすめに固定", "おすすめから除外", "自動に戻す").forEachIndexed { index, title ->
                choices[title] = {
                    a.model.habits.rule(a.home.apps.value?.scene() ?: "default", app.id(), (index + 1) % 3)
                    RecommendedWidget.refresh(a)
                    a.changed()
                }
            }
            val icons = LocalIconStyle.current
            val custom = app.icon().flattenToShortString() in icons.overrides
            if (custom) choices["全体に合わせる"] = { icons.change(app.icon(), null).save(a) }
            else choices["元のアイコンを使う"] = { icons.change(app.icon(), "original").save(a) }
            if (icons.pack.isNotEmpty()) choices["パック内のアイコンを選ぶ"] = {
                a.overlay = Overlay.Options
                pickingIcon = true
            }
            choices["別名を編集"] = { a.overlay = Overlay.Alias }
            choices["学習を消去"] = { a.overlay = Overlay.Forget }
            choices["アプリ情報"] = { a.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                ("package:" + app.icon().packageName).toUri())) }
            app.title()
        }
        Overlay.Web -> {
            Destinations.order(a.prefs).forEach { index ->
                val site = Destinations.all[index]
                choices[site.name()] = { a.web(query, URI.create(site.link(query))) }
            }
            WebRequest.directLink(query)?.let { link -> choices["リンクを開く"] = { a.web(query, link) } }
            if (choices.isEmpty()) "検索先がありません" else "ブラウザーで検索"
        }
        else -> return
    }
    AlertDialog(onDismissRequest = dismiss, properties = secure,
        title = if (menu == Overlay.Web) null else ({ Text(title) }),
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (menu == Overlay.Web) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text("検索語　$query")
                }
                choices.forEach { (label, action) ->
                    Box(Modifier.fillMaxWidth().heightIn(min = Size.touch).clickable { dismiss(); action() },
                        contentAlignment = Alignment.CenterStart) { Text(label) }
                }
            }
        }, confirmButton = { TextButton(onClick = dismiss) { Text("閉じる") } })
}

private fun PaletteActivity.gesturePanel() {
    if (!SystemShade.open(this)) say("画面の左上端から下にスワイプしてください")
}
