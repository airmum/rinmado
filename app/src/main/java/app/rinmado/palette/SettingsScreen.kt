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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy

import app.rinmado.palette.ui.components.*
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space

internal val settingsSecure = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)

private val groups = linkedMapOf(
    "home" to ("見た目" to "配色、壁紙、時計、アプリ一覧"),
    "input" to ("入力と検索" to "専用ABC、Fn、Web検索、ジェスチャー"),
    "notifications" to ("通知" to "帯の表示とアプリごとの通知"),
    "suggestions" to ("おすすめと学習" to "場面、検索対象、利用履歴"),
    "widgets" to ("ウィジェット" to "内蔵・他社製の配置とおすすめウィジェット"),
    "help" to ("ヘルプと復旧" to "配置の復旧、設定の引き継ぎ、ライセンス"),
)

@Composable
internal fun SettingsScreen(
    a: PaletteActivity, apps: List<DeviceIndex.Entry>, initial: String,
    back: () -> Unit, board: () -> Unit, preview: Boolean = false,
) {
    var page by rememberSaveable(initial) { mutableStateOf(a.settingsPosition?.page ?: initial) }
    var query by rememberSaveable(initial) { mutableStateOf(a.settingsPosition?.query.orEmpty()) }
    var revision by remember { mutableIntStateOf(0) }
    if (!preview) DisposableEffect(a) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            revision++
            if (key?.startsWith("recommendedWidget") == true || key?.startsWith("pin:") == true ||
                key?.startsWith("selfAuto:") == true || key?.startsWith("hide:") == true || key in listOf("habitMode", "activeScene", "scenes", "habitHistory")) {
                RecommendedWidget.refresh(a)
            }
        }
        a.prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            a.prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    val settings = remember(a, revision, query, apps) {
        SettingsState(a, apps, query.trim(), a.prefs.all)
    }

    Surface(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            val wide = maxWidth >= Size.wide
            val parent = when {
                query.isNotEmpty() -> page
                page == "scenes" && initial != "scenes" -> "suggestions"
                page.isNotEmpty() && !wide && page != initial -> ""
                else -> null
            }
            // A local function reference compares equal across different captured parents.
            // Use a lambda so the dispatcher and the visible button follow the same page.
            val navigateUp: () -> Unit = {
                if (parent == null) back() else {
                    query = ""
                    page = parent
                }
            }
            @Composable fun panel(shownPage: String, shownQuery: String, shownSettings: SettingsState) {
                val searching = shownQuery.isNotBlank()
                val openBoard = {
                    a.settingsPosition = PaletteActivity.SettingsPosition(page, query)
                    board()
                }
                val selected = shownPage.ifEmpty { if (wide) "home" else "" }
                Column {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        TextButton(onClick = navigateUp) { Text("← 戻る") }
                        Text(if (searching || selected == "") "設定" else groups[selected]?.first ?: "場面",
                            style = MaterialTheme.typography.titleLarge)
                    }
                    if (shownPage.isEmpty() || wide || searching) {
                        OutlinedTextField(shownQuery, { query = it }, Modifier.fillMaxWidth().padding(horizontal = Space.m),
                            label = { Text("設定を検索") }, singleLine = true,
                            trailingIcon = { if (shownQuery.isNotEmpty()) TextButton({ query = "" }) { Text("消去") } })
                    }
                    Row(Modifier.weight(1f)) {
                        if (!searching && (wide || shownPage.isEmpty())) {
                            Column((if (wide) Modifier.weight(1f) else Modifier.fillMaxWidth())
                                .verticalScroll(rememberScrollState()).padding(vertical = Space.s)) {
                                groups.forEach { (id, info) ->
                                    SettingRow(SettingItem(info.first, info.second, SettingRowKind.Choice),
                                        onClick = { page = id },
                                        modifier = if (selected == id) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier)
                                }
                            }
                        }
                        if (selected.isNotEmpty() || searching) key(selected, searching) {
                            val scroll = rememberScrollState()
                            LaunchedEffect(shownQuery) { if (searching) scroll.scrollTo(0) }
                            Column(Modifier.weight(1.65f).verticalScroll(scroll).padding(vertical = Space.s)) {
                                var empty by remember { mutableStateOf(false) }
                                Column(Modifier.onSizeChanged { empty = it.height == 0 }) {
                                    if (searching || selected == "home") shownSettings.AppearanceSettings()
                                    if (searching || selected == "input") shownSettings.InputSettings()
                                    if (searching || selected == "notifications") shownSettings.NoticeSettings()
                                    if (searching || selected == "suggestions") shownSettings.SuggestionSettings {
                                        query = ""
                                        page = "scenes"
                                    }
                                    if (searching || selected == "widgets") shownSettings.WidgetSettings(openBoard)
                                    if (searching || selected == "help") shownSettings.HelpSettings(openBoard)
                                    if (!searching && selected == "scenes") shownSettings.SceneEditor()
                                }
                                if (searching && empty) Text("一致する設定はありません", Modifier.padding(Space.m))
                                Spacer(Modifier.height(Space.xl))
                            }
                        }
                    }
                }
            }
            PredictivePage(!preview && parent != null && a.page == Page.Settings && a.overlay == null,
                navigateUp, destination = {
                    panel(parent.orEmpty(), "", SettingsState(a, apps, "", settings.saved))
                }) { panel(page, query, settings) }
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
    fun matches(vararg terms: String) = terms.any { it.contains(query, ignoreCase = true) }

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
                             confirm: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, properties = settingsSecure,
        title = { Text(title) }, text = { Text(detail, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { dismiss(); confirm() }) { Text(label) } },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } })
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
