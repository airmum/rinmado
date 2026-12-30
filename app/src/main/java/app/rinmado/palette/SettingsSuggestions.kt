package app.rinmado.palette

import android.Manifest.permission.READ_CALENDAR
import android.Manifest.permission.READ_CONTACTS
import android.content.Intent
import androidx.core.net.toUri
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import app.rinmado.palette.ui.theme.Space
import java.time.ZonedDateTime

@Composable
internal fun SettingsState.SuggestionSettings(scenes: () -> Unit) {
    Preview(setOf("suggestionCount", "suggestionColumns", "suggestionNames", "suggestionBadges"),
        "おすすめ件数 列数 アプリ名 バッジ 通知件数", { TilePreview() }) {
        Choice("suggestionCount", "おすすめ件数", "画面に収まる最大件数。0件で非表示", 4,
            (0..24).map { "$it 件" } )
        Choice("suggestionColumns", "おすすめ列数", "横に並ぶアプリの数を選びます", 4,
            (3..6).map { "$it 列" }, (3..6).toList())
        Toggle("suggestionNames", "アプリ名を表示", "アイコンの下に名前が出ます", true)
        Toggle("suggestionBadges", "通知件数を表示", "アイコンの上にバッジが出ます", true)
    }
    val habits = a.model.habits
    val selection = HabitSettings.resolve(habits, prefs, ZonedDateTime.now())
    val current = selection.scene()
    val currentLabel = if (selection.confirmed()) current.name() else "${current.name()}（接続未確認）"
    val title = "Rinmado のおすすめ表示"
    if (matches(title, "固定 除外 自動 場面")) {
        key(current.id()) {
            SettingsChoice(title, "「$currentLabel」での表示。初期設定は除外です",
                listOf("自動", "固定", "除外"), habits.ruleMode(current.id(), habits.launcherId)) {
                habits.rule(current.id(), habits.launcherId, it)
                a.changed()
            }
        }
    }
    Toggle("home.showScene", "ホームに場面と並び順を表示", "非表示でも場面は自動で切り替わります", false)
    Choice("habitMode", "おすすめの順序", "利用履歴による並び替えは画面消灯後に反映します", 0,
        listOf("時間・場面に合わせる", "最近使った順", "よく開く順", "名前順"), listOf(0, 1, 2, 4))
    Action("activeScene scenes pin: hide: scene.bt: scene.wifi: Bluetooth Wi-Fi 曜日 時間", "場面を選ぶ・編集する",
        "自動切替の条件と固定・除外を設定できます", currentLabel, scenes)
    Toggle("rememberLaunches", "起動履歴を記録", "開いたアプリと検索語の先頭最大4文字を端末に保存します", true)


    var message by remember { mutableStateOf("") }
    listOf(Triple("events", "カレンダーの予定", READ_CALENDAR), Triple("contacts", "連絡先", READ_CONTACTS))
        .forEach { (key, title, permission) ->
            val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                update { putBoolean(key, granted) }
                message = if (granted) "" else "端末の設定で$title のアクセスを許可してください"
            }
            Toggle(key, title, "端末の$title が検索対象になります", false) { enable ->
                if (enable && !a.allowed(permission)) request.launch(permission)
                else update { putBoolean(key, enable) }
            }
            if (flag(key, false) && !a.allowed(permission) && matches(key, title)) {
                TextButton({ request.launch(permission) }) { Text("$title のアクセスを許可") }
            }
        }
    fun folder(uri: Uri?) {
        val grant = Intent.FLAG_GRANT_READ_URI_PERMISSION
        val old = prefs.getString("folder", null)
        runCatching {
            if (uri != null) a.contentResolver.takePersistableUriPermission(uri, grant)
            update { putString("folder", uri?.toString()) }
            if (old != null && old != uri?.toString()) {
                runCatching { a.contentResolver.releasePersistableUriPermission(old.toUri(), grant) }
            }
        }.onSuccess { message = "" }.onFailure { message = "このフォルダは利用できません" }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) folder(uri)
    }
    Action("folder", "フォルダ", "選んだフォルダ内のファイルも検索します",
        if (prefs.contains("folder")) "選択済み" else "未選択") {
        runCatching { picker.launch(null) }.onFailure { message = "ファイル選択画面を開けません" }
    }
    if (message.isNotEmpty()) Text(message, Modifier.padding(Space.m))
    var confirm by remember { mutableStateOf("") }
    if (prefs.contains("folder") && matches("folder", "フォルダの解除", "検索対象から外します")) {
        TextButton({ confirm = "folder" }) { Text("フォルダの解除", color = MaterialTheme.colorScheme.error) }
    }
    if (matches("habitHistory usage:", "履歴の消去", "起動履歴と短い検索語を消します")) {
        TextButton({ confirm = "history" }) { Text("履歴の消去", color = MaterialTheme.colorScheme.error) }
    }
    when (confirm) {
        "folder" -> SettingsConfirm("フォルダの解除", "検索対象から外し、アクセス権を手放します。", "解除", { confirm = "" }) {
            folder(null)
        }
        "history" -> SettingsConfirm("履歴の消去", "起動履歴と短い検索語を消します。元に戻せません。", "消去", { confirm = "" }) {
            a.home.forgetHistory { ok ->
                RecommendedWidget.refresh(a.applicationContext)
                if (!a.isDestroyed) {
                    a.changed()
                    a.say(if (ok) "起動履歴を消去しました" else "履歴を保存先から消去できませんでした")
                }
            }
        }
    }
}


@Composable
internal fun SettingsState.WidgetSettings(board: () -> Unit) {
    if (query.isEmpty()) Text("ホームの配置", Modifier.padding(horizontal = Space.m, vertical = Space.s),
        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
    Action("board.v3", "ウィジェットの配置", "内蔵・他社製の追加、移動、サイズの変更", click = board)
    Toggle("one.homeExternalWidgets", "外画面のウィジェット", "他社製も収まる範囲で表示します。残りはウィジェット画面に残ります", false)
    if (query.isEmpty()) Text("他のホームで使うおすすめ", Modifier.padding(horizontal = Space.m, vertical = Space.s),
        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
    Choice(RecommendedWidget.MODE, "おすすめウィジェットの順序", "他のホームで使う並び順です", -1,
        listOf("ホームと同じ", "時間・場面に合わせる", "最近使った順", "よく開く順", "名前順"), listOf(-1, 0, 1, 2, 4))
    Choice(RecommendedWidget.SHAPE, "おすすめウィジェットの向き", "アイコンを並べる方向を選べます", 0,
        listOf("自動", "横", "縦"))
    Toggle(RecommendedWidget.LABELS, "おすすめウィジェットのアプリ名", "他のホームでもアプリ名が出ます", false)
    Toggle(RecommendedWidget.COMPACT, "小さいアイコン", "おすすめウィジェットに多くのアプリが並びます", false)
    Toggle(RecommendedWidget.BACKGROUND, "背景を表示", "おすすめウィジェットに背景が付きます", false)
}
