package app.rinmado.palette

import androidx.core.content.edit

import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.rinmado.palette.ui.components.*
import app.rinmado.palette.ui.theme.*

internal val fnLabels = linkedMapOf("camera" to "カメラ", "light" to "ライト", "sound" to "着信音",
    "volume" to "音量", "notices" to "通知", "settings" to "設定", "" to "未設定")
private val gestures = listOf("上スワイプ", "下スワイプ", "左スワイプ", "右スワイプ", "ダブルタップ")
private val actions = listOf("Rinmado の通知", "アプリ一覧", "ウィジェット", "検索", "端末IME", "専用ABC",
    "場面を変更", "ホーム設定", "何もしない", "指定アプリ", "音量", "ホーム編集", "Android の通知パネル")
private val defaults = listOf(1, 12, 2, 3, 8)

@Composable
internal fun SettingsFnDialog(a: PaletteActivity, apps: List<DeviceIndex.Entry>, key: String, dismiss: () -> Unit) {
    val pref = "fn.$key"
    val current = a.prefs.getString(pref, KeyInput.defaultFn(key))
    val options = fnLabels.map { ChoiceOption(it.key, it.value) } +
        ChoiceOption("app", "アプリを選ぶ", apps.find { it.id() == current }?.title().orEmpty())
    var chosen by remember(key) { mutableStateOf(current?.takeIf { it in fnLabels } ?: "app") }
    var picker by remember { mutableStateOf(false) }
    fun save(value: String) {
        a.prefs.edit { putString(pref, value) }
        a.changed()
        dismiss()
    }
    if (picker) SettingsAppPicker(apps, { picker = false }, ::save)
    else ChoiceDialog("Fn + $key", options, setOf(chosen), ChoiceMode.Single, { chosen = it.first() },
        { if (chosen == "app") picker = true else save(chosen) }, dismiss)
}

@Composable
internal fun SettingsState.InputSettings() {
    var trial by remember { mutableStateOf("") }
    Preview(setOf("home.abcSize.v2", "keyFeel"), "ABC サイズ 試し打ち 押し心地", {
        Column {
            Text(trial.ifEmpty { "試し打ち" }, Modifier.padding(Space.s))
            val roomy = int("home.abcSize.v2", 48) == 56
            val haptics = flag("keyHaptics", true)
            val feel = int("keyFeel", 1)
            Row {
                "ZXCVBNM".forEach { letter ->
                    val key = letter.toString()
                    AbcKey(AbcKeyState(key), { trial = (trial + key).takeLast(16) },
                        Modifier.weight(LayoutRatio.letterKey), roomy = roomy, haptics = haptics, feel = feel)
                }
                AbcKey(AbcKeyState("⌫", "削除", functionKey = true), { trial = trial.dropLast(1) },
                    Modifier.weight(LayoutRatio.functionKey), roomy = roomy, haptics = haptics, feel = feel,
                    onRepeat = { trial = trial.dropLast(1) })
            }
        }
    }) {
        Choice("keyFeel", "キーの押し心地", "押し込みの深さと戻り方を選べます", 1,
            listOf("軽快", "標準", "やわらか"))
        Choice("home.abcSize.v2", "ABC サイズ", "キーの高さを選んで試し打ちできます", 48,
            listOf("標準", "ゆったり"), listOf(48, 56))
    }
    Toggle("keyHaptics", "触覚フィードバック", "キーを押すと軽く振動します", true)
    var fn by remember { mutableStateOf<String?>(null) }
    Action("fn.* " + ('A'..'Z').joinToString { "fn.$it" }, "Fn の割り当て", "文字キーにアプリや端末操作を登録します") { fn = "" }
    if (fn == "") {
        AlertDialog(onDismissRequest = { fn = null }, properties = settingsSecure,
            title = { Text("割り当てるキー") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    KeyInput.ABC.joinToString("").forEach { c ->
                        val id = prefs.getString("fn.$c", KeyInput.defaultFn(c.toString())).orEmpty()
                        SettingRow(SettingItem("Fn + $c", fnLabels[id] ?: apps.find { it.id() == id }?.title().orEmpty()),
                            onClick = { fn = c.toString() })
                    }
                }
            }, confirmButton = { TextButton({ fn = null }) { Text("閉じる") } })
    } else fn?.let { SettingsFnDialog(a, apps, it) { fn = null } }
    Toggle("shortcutABC", "検索ショートカットで専用ABCを使う", "ホームと同じ専用ABCを表示します。オフにすると端末のキーボードを使います", true)

    Toggle("shortcut.clear", "入力前はキーボードだけを表示", "起動直後は背後の画面とキーボードを表示します。入力すると検索欄が現れます", true)

    var aliases by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<String?>(null) }
    Action("alias:", "アプリの別名", "好きな読みでアプリを検索できるようにします") { aliases = true }
    if (aliases) SettingsAppPicker(apps, { aliases = false }) { selected = it }
    selected?.let { id ->
        val key = "alias:$id"
        var reading by remember(id) { mutableStateOf(prefs.getString(key, "").orEmpty()) }
        AlertDialog(onDismissRequest = { selected = null }, properties = settingsSecure,
            title = { Text(apps.find { it.id() == id }?.title().orEmpty() + "の別名") },
            text = { OutlinedTextField(reading, { reading = it }, label = { Text("読み・別名") }) },
            confirmButton = { TextButton({
                AppCatalog.invalidate()
                update { putString(key, reading.trim()) }
                selected = null
            }) { Text("保存") } },
            dismissButton = { TextButton({ selected = null }) { Text("取消") } })
    }
    var shortcutError by remember { mutableStateOf(false) }
    Action("shortcut", "検索ショートカットを追加", "対応するホームに検索ボタンを置きます") {
        shortcutError = !runCatching {
            val service = requireNotNull(a.getSystemService(ShortcutManager::class.java))
            service.isRequestPinShortcutSupported && service.requestPinShortcut(ShortcutInfo.Builder(a, "search").build(), null)
        }.getOrDefault(false)
    }
    if (shortcutError) Text("このホームには追加できません", Modifier.padding(Space.s))
    var sites by remember { mutableStateOf(false) }
    Action("sites webEngine", "Web検索先", "決定キーで先頭を検索。すべて外すとWeb検索の行が消えます",
        Destinations.order(prefs).joinToString { Destinations.all[it].name }.ifEmpty { "なし" }) { sites = true }
    if (sites) SiteEditor { sites = false }
    Toggle(SearchExpansion.SETTINGS, "端末設定も検索する", "画面、音、通知、アプリ管理などの設定を開きます", false)
    Toggle(SearchExpansion.DORMANT, "休止中のアプリも検索する", "Androidが公開する休止中のアプリを見つけ、アプリ情報を開きます", false)
    Toggle(SearchExpansion.SHORTCUTS, "アプリのショートカットも検索する", "既定のホームとして許可されているときにアプリの操作を検索します", false)
    if (flag(SearchExpansion.SHORTCUTS, false) && !SearchExpansion.shortcutAccess(a) &&
        matches(SearchExpansion.SHORTCUTS, "アプリのショートカットも検索する")) {
        Text("現在のホームではショートカットにアクセスできません", Modifier.padding(Space.s))
    }
    var pick by remember { mutableStateOf<String?>(null) }
    gestures.forEachIndexed { i, title ->
        val key = "gesture.$i"
        val old = int(key, defaults[i])
        val code = if (old == 0 && flag("$key.system", false)) 12 else old
        if (matches(key, "$key.system", "$key.app", title, "ジェスチャー", "ホームの空き地で操作できます")) {
            SettingsChoice(title, "ホームの空き地で操作できます", actions, code) { id ->
                if (id == 9) pick = key else update {
                    putInt(key, if (id == 12) 0 else id)
                    putBoolean("$key.system", id == 12)
                }
            }
        }
    }
    pick?.let { key ->
        SettingsAppPicker(apps, { pick = null }) { id ->
            update { putInt(key, 9); putString("$key.app", id); putBoolean("$key.system", false) }
        }
    }
}

@Composable
private fun SettingsState.SiteEditor(dismiss: () -> Unit) {
    var order by remember { mutableStateOf(Destinations.order(prefs).toList()) }
    AlertDialog(onDismissRequest = dismiss, properties = settingsSecure, title = { Text("Web検索先") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                (order + Destinations.all.indices.filterNot(order::contains)).forEach { id ->
                    key(id) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val i = order.indexOf(id)
                            Checkbox(i >= 0, { order = if (it) order + id else order - id })
                            Column(Modifier.weight(1f)) {
                                Text(Destinations.all[id].name())
                                if (i == 0) Text("決定キーで検索", style = MaterialTheme.typography.labelSmall)
                            }
                            if (i > 0) TextButton({ order = order.toMutableList().apply { add(i - 1, removeAt(i)) } }) {
                                Text("上へ")
                            }
                        }
                    }
                }
            }
        }, confirmButton = {
            TextButton({ update { putString("sites", order.joinToString(",")) }; dismiss() }) { Text("適用") }
        }, dismissButton = { TextButton(dismiss) { Text("取消") } })
}
