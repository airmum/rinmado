package app.rinmado.palette

import android.Manifest.permission.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.rinmado.palette.ui.components.*
import app.rinmado.palette.ui.theme.*
import java.time.ZonedDateTime
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val weekdays = listOf("指定なし", "毎日", "平日", "土日")
private fun timeLabel(minute: Int) = String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60)

@Composable
internal fun SettingsState.SceneEditor() {
    val habits = a.model.habits
    val scenes = habits.scenes()
    val current = HabitSettings.activeScene(habits, prefs, ZonedDateTime.now())
    val ids = listOf("auto", "default") + scenes.map { it.id() }
    val labels = listOf("自動", "通常") + scenes.map { it.name() }
    SettingsChoice("今の場面", "手動で選ぶと自動切替が止まります", labels,
        ids.indexOf(prefs.getString("activeScene", "auto"))) { update { putString("activeScene", ids[it]) } }
    var rules by remember { mutableStateOf<Habits.Scene?>(null) }
    Action("pin: hide:", "固定と除外", "この場面のおすすめを編集します", current.name()) { rules = current }
    rules?.let { scene ->
        var search by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { rules = null }, properties = settingsSecure,
            title = { Text(scene.name() + "のおすすめ") },
            text = {
                Column {
                    OutlinedTextField(search, { search = it }, label = { Text("アプリを検索") }, singleLine = true)
                    LazyColumn(Modifier.heightIn(max = Size.dialogContentHeight)) {
                        items(apps.filter { it.title().contains(search, true) }, key = { it.id() }) { app ->
                            val mode = when (app.id()) {
                                in habits.pinned(scene.id()) -> 1
                                in habits.hidden(scene.id()) -> 2
                                else -> 0
                            }
                            SettingsChoice(app.title(), "", listOf("自動", "固定", "除外"), mode) {
                                habits.rule(scene.id(), app.id(), it)
                                a.changed()
                            }
                        }
                    }
                }
            }, confirmButton = { TextButton({ rules = null }) { Text("閉じる") } })
    }
    Text("接続条件、曜日と時間、通常の順に選びます。同じ条件では上の場面が優先されます。",
        Modifier.padding(Space.m), style = MaterialTheme.typography.bodyMedium)
    var editing by remember { mutableStateOf<Habits.Scene?>(null) }
    scenes.forEachIndexed { i, s ->
        val summary = buildList {
            if (prefs.contains("scene.bt:${s.id()}")) add("Bluetooth")
            if (prefs.contains("scene.wifi:${s.id()}")) add("Wi-Fi")
            if (s.days() in 1..3) add(weekdays[s.days()] + " " + timeLabel(s.start()) + "〜" +
                (if (s.start() > s.end()) "翌" else "") + timeLabel(s.end()))
        }.joinToString(" / ").ifEmpty { "手動のみ" }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingRow(SettingItem(s.name(), summary, SettingRowKind.Choice), { editing = s }, Modifier.weight(1f))
            if (i > 0) TextButton({
                val sorted = scenes.toMutableList().apply { add(i - 1, removeAt(i)) }
                habits.writeScenes(sorted)
                a.changed()
            }) { Text("上へ") }
        }
    }
    FilledTonalButton({ editing = Habits.Scene(UUID.randomUUID().toString(), "", 0, 540, 1080) },
        Modifier.padding(Space.m)) { Text("＋ 場面を追加") }
    editing?.let { SceneForm(it) { editing = null } }
}

@Composable
private fun SettingsState.SceneForm(original: Habits.Scene, close: () -> Unit) {
    val habits = a.model.habits
    val id = original.id()
    val newScene = original.name().isEmpty()
    var name by remember { mutableStateOf(original.name()) }
    var days by remember { mutableIntStateOf(original.days().coerceIn(0, 3)) }
    var start by remember { mutableStateOf(timeLabel(original.start())) }
    var end by remember { mutableStateOf(timeLabel(original.end())) }
    var bt by remember { mutableStateOf(prefs.getString("scene.bt:$id", null)) }
    var wifi by remember { mutableStateOf(prefs.getString("scene.wifi:$id", null)) }
    var error by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf(false) }
    var selectBt by remember { mutableStateOf(false) }
    var paired by remember { mutableStateOf<List<String>>(emptyList()) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        when {
            it[BLUETOOTH_CONNECT] == true -> selectBt = true
            it[ACCESS_FINE_LOCATION] == true -> wifi = SceneConnections.currentWifi(a).orEmpty()
            else -> error = "許可されなかったため、接続条件を追加できません"
        }
    }
    LaunchedEffect(selectBt) {
        if (selectBt) paired = withContext(Dispatchers.IO) { SceneConnections.paired(a) }
    }
    fun minutes(text: String): Int? {
        val parts = text.trim().replace('：', ':').split(':')
        if (parts.size != 2) return null
        val h = parts.first().toIntOrNull()?.takeIf { it in 0..23 } ?: return null
        val m = parts.last().toIntOrNull()?.takeIf { it in 0..59 } ?: return null
        return h * 60 + m
    }
    fun save() {
        val title = name.trim()
        val from = if (days == 0) original.start() else minutes(start)
        val until = if (days == 0) original.end() else minutes(end)
        val scenes = habits.scenes()
        when {
            !newScene && original !in scenes -> error = "場面が変わりました。開き直してください"
            title.isBlank() -> error = "名前を入力してください"
            title in listOf("通常", "自動") || scenes.any { it.id() != id && it.name() == title } ->
                error = "この名前は使用中です"
            from == null || until == null || days > 0 && from == until ->
                error = "開始と終了は異なる時刻を 09:00 の形式で指定してください"
            wifi?.isBlank() == true || bt?.isBlank() == true -> error = "接続条件の名前を指定してください"
            else -> {
                habits.saveScene(Habits.Scene(id, title, days, from, until))
                update { putString("scene.bt:$id", bt); putString("scene.wifi:$id", wifi) }
                close()
            }
        }
    }
    AlertDialog(onDismissRequest = close, properties = settingsSecure,
        title = { Text(if (newScene) "新しい場面" else "場面を編集") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                OutlinedTextField(name, { if (it.length <= 24) name = it }, label = { Text("場面の名前") }, singleLine = true)
                Text("条件", style = MaterialTheme.typography.titleMedium)
                SettingsChoice("曜日と時間", "終了が早い場合は翌日まで続きます", weekdays, days) { days = it }
                if (days > 0) {
                    OutlinedTextField(start, { start = it }, label = { Text("開始時刻（09:00）") }, singleLine = true)
                    OutlinedTextField(end, { end = it }, label = { Text("終了時刻（18:00）") }, singleLine = true)
                }
                Text("接続条件はどれか一つの一致で切り替わります。接続履歴は残りません。",
                    style = MaterialTheme.typography.bodyMedium)
                TextButton({
                    error = ""
                    if (a.allowed(BLUETOOTH_CONNECT)) selectBt = true
                    else permissions.launch(arrayOf(BLUETOOTH_CONNECT))
                }) { Text("Bluetooth 機器を選ぶ") }
                if (selectBt) {
                    paired.forEach { device ->
                        TextButton({ bt = device; selectBt = false }) { Text(device) }
                    }
                    TextButton({ bt = ""; selectBt = false }) { Text("機器名を入力") }
                }
                bt?.let {
                    OutlinedTextField(it, { text -> bt = text }, label = { Text("Bluetooth 機器名") }, singleLine = true)
                    TextButton({ bt = null }) { Text("Bluetooth 条件を外す") }
                }
                Text("Wi-Fi 名の確認には正確な位置情報の許可が必要です。GPS は使いません。",
                    style = MaterialTheme.typography.bodyMedium)
                TextButton({
                    error = ""
                    if (a.allowed(ACCESS_FINE_LOCATION)) wifi = SceneConnections.currentWifi(a).orEmpty()
                    else permissions.launch(arrayOf(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION))
                }) { Text("Wi-Fi 条件を追加・更新") }
                wifi?.let {
                    OutlinedTextField(it, { text -> wifi = text }, label = { Text("Wi-Fi 名（SSID）") }, singleLine = true)
                    TextButton({ wifi = null }) { Text("Wi-Fi 条件を外す") }
                }
                if (!newScene) TextButton({ deleting = true }) { Text("場面を削除", color = MaterialTheme.colorScheme.error) }
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        }, confirmButton = { TextButton(::save) { Text("保存") } },
        dismissButton = { TextButton(close) { Text("取消") } })
    if (deleting) SettingsConfirm("場面を削除", "この場面の固定と除外も解除されます。", "削除", { deleting = false }) {
        habits.deleteScene(id)
        a.changed()
        close()
    }
}
