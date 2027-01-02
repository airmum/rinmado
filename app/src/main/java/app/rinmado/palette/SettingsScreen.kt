package app.rinmado.palette

import androidx.core.content.edit

import android.content.SharedPreferences
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy

import app.rinmado.palette.ui.components.*
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space

internal val settingsSecure = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)

private data class SettingsGroup(val title: String, val description: String, val icon: Int)

private val groups = linkedMapOf(
    "input" to SettingsGroup("入力と検索", "専用ABC、検索対象、Web検索、Fn", R.drawable.setting_keyboard),
    "home" to SettingsGroup("見た目とホーム", "テーマ、アイコン、時計、壁紙、アプリ一覧", R.drawable.setting_appearance),
    "suggestions" to SettingsGroup("おすすめと学習", "並び順、場面、固定・除外、利用履歴", R.drawable.setting_learning),
    "notifications" to SettingsGroup("通知", "表示範囲、優先順位、通知件数、操作", R.drawable.action_notices),
    "widgets" to SettingsGroup("ウィジェット", "内蔵部品、他社製、配置", R.drawable.setting_widgets),
    "help" to SettingsGroup("データ・復旧と情報", "設定の引き継ぎ、復旧、ライセンス", R.drawable.setting_help),
)

@Composable
private fun SettingsGroupRow(group: SettingsGroup, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    ComponentPanel(
        Modifier.fillMaxWidth().semantics { this.selected = selected },
        role = if (selected) SurfaceRole.Selected else SurfaceRole.Content,
        onClick = onClick,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = Size.settingRow).padding(Space.s),
            horizontalArrangement = Arrangement.spacedBy(Space.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(Size.cardIcon), contentAlignment = Alignment.Center) {
                Icon(painterResource(group.icon), null, Modifier.size(Size.icon),
                    tint = if (selected) colors.onSecondaryContainer else colors.primary)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                Text(group.title, style = MaterialTheme.typography.titleMedium)
                Text(group.description, style = MaterialTheme.typography.bodySmall,
                    color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant)
            }
            Text("›", style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun SearchGroup(title: String, content: @Composable () -> Unit) {
    // Measure the results first. No heading or gap is placed for an empty group.
    Layout(content = {
        Text(title, Modifier.padding(horizontal = Space.m, vertical = Space.xs).semantics { heading() },
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        Column(content = { content() })
    }, modifier = Modifier.fillMaxWidth()) { children, constraints ->
        val loose = constraints.copy(minHeight = 0)
        val body = children[1].measure(loose)
        if (body.height == 0) {
            layout(constraints.maxWidth, constraints.minHeight) {}
        } else {
            val heading = children[0].measure(loose)
            val gap = Space.s.roundToPx()
            val height = (heading.height + body.height + gap).coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(constraints.maxWidth, height) {
                heading.placeRelative(0, 0)
                body.placeRelative(0, heading.height)
            }
        }
    }
}

@Composable
internal fun SettingsScreen(
    a: PaletteActivity, apps: List<DeviceIndex.Entry>, initial: String,
    back: () -> Unit, board: () -> Unit, preview: Boolean = false,
) {
    val restored = remember(initial) { a.settingsPosition }
    var page by rememberSaveable(initial) { mutableStateOf(restored?.page ?: initial) }
    var query by rememberSaveable(initial) { mutableStateOf(restored?.query.orEmpty()) }
    var searchOpen by rememberSaveable(initial) { mutableStateOf(query.isNotEmpty()) }
    var requestSearchFocus by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var revision by remember { mutableIntStateOf(0) }
    if (!preview) DisposableEffect(a) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            revision++
            if (key?.startsWith("recommendedWidget") == true || key?.startsWith("pin:") == true ||
                key?.startsWith("selfAuto:") == true || key?.startsWith("hide:") == true || key in listOf("habitMode", "activeScene", "scenes", "habitHistory", "palette", "theme")) {
                RecommendedWidget.refresh(a)
            }
        }
        a.prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { a.prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val settings = remember(a, revision, query, apps) {
        SettingsState(a, apps, query.trim(), a.prefs.all)
    }

    Surface(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            val availableWidth = maxWidth
            val wide = maxWidth >= Size.wide && maxHeight >= Size.compactHeight &&
                (LocalDensity.current.fontScale < 1.5f || maxWidth >= Size.wide + Size.settingsNavWidth / 2)
            val navWidth = minOf(Size.settingsNavWidth, maxWidth * .38f)
            val parent = when {
                query.isNotEmpty() || searchOpen -> page
                page == "scenes" && initial != "scenes" -> "suggestions"
                page.isNotEmpty() && !wide && page != initial -> ""
                else -> null
            }
            val navigateUp: () -> Unit = {
                if (parent == null) back() else {
                    query = ""
                    searchOpen = false
                    requestSearchFocus = false
                    page = parent
                }
            }
            @Composable fun panel(shownPage: String, shownQuery: String, shownSettings: SettingsState, showSearch: Boolean) {
                val searching = shownQuery.isNotBlank()
                val selected = shownPage.ifEmpty { if (wide) groups.keys.first() else "" }
                val title = if (searching || selected == "" || wide) "設定" else groups[selected]?.title ?: "場面"
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().heightIn(min = Size.touch).padding(horizontal = Space.xs),
                        verticalAlignment = Alignment.CenterVertically) {
                        ComponentIconAction("戻る", navigateUp) { Text("←", style = MaterialTheme.typography.titleLarge) }
                        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                        if (!wide && shownPage.isNotEmpty() && !showSearch && !searching) {
                            ComponentAction("検索", { searchOpen = true; requestSearchFocus = true }, role = ActionRole.Secondary)
                        }
                    }
                    if (shownPage.isEmpty() || wide || searching || showSearch) {
                        val fieldModifier = Modifier.fillMaxWidth().padding(horizontal = Space.m)
                        OutlinedTextField(shownQuery, { query = it },
                            if (showSearch) fieldModifier.focusRequester(searchFocus) else fieldModifier,
                            label = { Text("設定を検索") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                            trailingIcon = { if (shownQuery.isNotEmpty()) TextButton({ query = "" }) { Text("消去") } })
                        if (showSearch) LaunchedEffect(requestSearchFocus) {
                            if (requestSearchFocus) {
                                searchFocus.requestFocus()
                                keyboard?.show()
                                requestSearchFocus = false
                            }
                        }
                    }
                    Spacer(Modifier.height(Space.xs))
                    Row(Modifier.weight(1f)) {
                        if (!searching && (wide || shownPage.isEmpty())) {
                            Column((if (wide) Modifier.width(navWidth) else Modifier.fillMaxWidth())
                                .background(MaterialTheme.colorScheme.surface)
                                .verticalScroll(rememberScrollState()).padding(Space.xs),
                                verticalArrangement = Arrangement.spacedBy(Size.zero)) {
                                groups.entries.forEachIndexed { index, (id, group) ->
                                    SettingsGroupRow(group, selected == id) { page = id; searchOpen = false }
                                    if (index != groups.size - 1) HorizontalDivider(
                                        Modifier.padding(start = Size.cardIcon + Space.l, end = Space.s),
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                    )
                                }
                            }
                        }
                        if (selected.isNotEmpty() || searching) key(selected, searching) {
                            val restoredScroll = restored?.takeIf { it.page == shownPage && it.query == shownQuery }?.scroll ?: 0
                            val scroll = rememberScrollState(restoredScroll)
                            LaunchedEffect(shownQuery) { if (searching && shownQuery != restored?.query) scroll.scrollTo(0) }
                            val openBoard = {
                                a.settingsPosition = PaletteActivity.SettingsPosition(page, query, scroll.value)
                                board()
                            }
                            val openScenes = { query = ""; searchOpen = false; page = "scenes" }
                            CompositionLocalProvider(LocalSettingPaneWidth provides (if (wide && !searching) availableWidth - navWidth else availableWidth)) {
                                Column(Modifier.weight(1f).verticalScroll(scroll).padding(vertical = Space.s)) {
                                    if (wide && !searching) Text(groups[selected]?.title ?: "場面",
                                        Modifier.padding(horizontal = Space.m, vertical = Space.xs).semantics { heading() },
                                        style = MaterialTheme.typography.titleMedium)
                                    var empty by remember { mutableStateOf(false) }
                                    Column(Modifier.onSizeChanged { empty = it.height == 0 }) {
                                        if (searching) {
                                            SearchGroup(groups.getValue("input").title) { shownSettings.InputSettings() }
                                            SearchGroup(groups.getValue("home").title) { shownSettings.AppearanceSettings() }
                                            SearchGroup(groups.getValue("suggestions").title) { shownSettings.SuggestionSettings(openScenes) }
                                            SearchGroup(groups.getValue("notifications").title) { shownSettings.NoticeSettings() }
                                            SearchGroup(groups.getValue("widgets").title) { shownSettings.WidgetSettings(openBoard) }
                                            SearchGroup(groups.getValue("help").title) { shownSettings.HelpSettings(openBoard) }
                                        } else when (selected) {
                                            "home" -> shownSettings.AppearanceSettings()
                                            "input" -> shownSettings.InputSettings()
                                            "notifications" -> shownSettings.NoticeSettings()
                                            "suggestions" -> shownSettings.SuggestionSettings(openScenes)
                                            "widgets" -> shownSettings.WidgetSettings(openBoard)
                                            "help" -> shownSettings.HelpSettings(openBoard)
                                            "scenes" -> shownSettings.SceneEditor()
                                        }
                                    }
                                    if (searching && empty) Text("一致する設定はありません", Modifier.padding(Space.m))
                                    Spacer(Modifier.height(Space.xl))
                                }
                            }
                        }
                    }
                }
            }
            PredictivePage(!preview && parent != null && a.page == Page.Settings && a.overlay == null,
                navigateUp, destination = {
                    panel(parent.orEmpty(), "", SettingsState(a, apps, "", settings.saved), false)
                }) { panel(page, query, settings, searchOpen) }
        }
    }
}

internal class SettingsState(
    val a: PaletteActivity, val apps: List<DeviceIndex.Entry>, val query: String,
    val saved: Map<String, *>,
) {
    val prefs = a.prefs
    fun int(key: String, default: Int) = saved[key] as? Int ?: default
    fun flag(key: String, default: Boolean) = saved[key] as? Boolean ?: default
    private val searchWords = Match.normalized(query).split(Regex("\\s+")).filter(String::isNotEmpty)
    fun matches(vararg terms: String): Boolean {
        if (searchWords.isEmpty()) return true
        val normalized = terms.map(Match::normalized)
        return searchWords.all { word -> normalized.any { word in it } }
    }

    fun update(block: SharedPreferences.Editor.() -> Unit) {
        prefs.edit(action = block)
        a.changed()
    }

    @Composable
    fun Action(key: String, title: String, detail: String, value: String = "", click: () -> Unit) {
        if (matches(key, title, detail)) {
            SettingRow(SettingItem(title, detail, SettingRowKind.Choice, value), onClick = click)
        }
    }

    @Composable
    fun Toggle(key: String, title: String, detail: String, default: Boolean,
               change: ((Boolean) -> Unit)? = null) {
        if (!matches(key, title, detail)) return
        SettingRow(SettingItem(title, detail, SettingRowKind.Toggle, checked = flag(key, default)),
            onClick = {}, onCheckedChange = { enabled ->
                when {
                    change != null -> change(enabled)
                    else -> update { putBoolean(key, enabled) }
                }
            })
    }

    @Composable
    fun Choice(key: String, title: String, detail: String, default: Int, labels: List<String>,
               ids: List<Int> = labels.indices.toList(),
               select: ((Int) -> Unit)? = null) {
        if (!matches(key, title, detail, *labels.toTypedArray())) return
        val current = int(key, default)
        SettingsChoice(title, detail, labels, ids.indexOf(current)) { index ->
            val id = ids[index]
            when {
                select != null -> select(id)
                else -> update { putInt(key, id) }
            }
        }
    }

    @Composable
    fun Preview(keys: Set<String>, terms: String, sample: @Composable () -> Unit,
                settings: @Composable ColumnScope.() -> Unit) {
        if (!matches(terms, keys.joinToString())) {
            Column(content = settings)
            return
        }
        SettingPreview(preview = sample, settings = settings)
    }
}

@Composable
internal fun SettingsChoice(title: String, detail: String, labels: List<String>, current: Int,
                            swatch: (@Composable (Int) -> Unit)? = null,
                            choose: (Int) -> Unit) {
    var selecting by remember { mutableStateOf<Int?>(null) }
    SettingRow(SettingItem(title, detail, SettingRowKind.Choice, labels.getOrNull(current).orEmpty()),
        onClick = { selecting = current })
    selecting?.let { index ->
        ChoiceDialog(title, labels.mapIndexed { i, label -> ChoiceOption(i.toString(), label) },
            setOf(index.toString()), ChoiceMode.Single, { selecting = it.first().toInt() },
            { selecting = null; choose(index) }, { selecting = null }, confirmEnabled = index in labels.indices,
            trailing = { option -> swatch?.invoke(option.id.toInt()) })
    }
}

@Composable
internal fun SettingsConfirm(title: String, detail: String, label: String, dismiss: () -> Unit,
                             destructive: Boolean = false, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, properties = settingsSecure,
        title = { Text(title) }, text = { Text(detail, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { ComponentAction(label, { dismiss(); confirm() },
            role = if (destructive) ActionRole.ConfirmDestructive else ActionRole.Primary) },
        dismissButton = { ComponentAction("取消", dismiss) })
}

@Composable
internal fun SettingsAppPicker(apps: List<DeviceIndex.Entry>, dismiss: () -> Unit, select: (String) -> Unit) {
    var filter by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = dismiss, properties = settingsSecure, title = { Text("アプリを選ぶ") },
        text = {
            Column {
                OutlinedTextField(filter, { filter = it }, label = { Text("名前で検索") }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = Size.dialogContentHeight)) {
                    items(apps.filter { it.title().contains(filter, true) || it.id().contains(filter, true) }) { entry ->
                        SettingRow(SettingItem(entry.title()), onClick = { dismiss(); select(entry.id()) })
                    }
                }
            }
        }, confirmButton = { TextButton(dismiss) { Text("閉じる") } })
}
