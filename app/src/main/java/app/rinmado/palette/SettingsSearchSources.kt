package app.rinmado.palette

import android.Manifest.permission.READ_CALENDAR
import android.Manifest.permission.READ_CONTACTS
import android.content.Intent
import androidx.core.net.toUri
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.rinmado.palette.ui.theme.Space

/** Preferences and permissions are unchanged when moving these rows to Input and Search. */
@Composable
internal fun SettingsState.SearchSourceSettings() {
    if (query.isBlank()) Text("検索対象", Modifier.padding(horizontal = Space.m, vertical = Space.s)
        .semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    Toggle(SearchExpansion.SETTINGS, "端末設定も検索する", "検索対象に画面、音、通知、アプリ管理などの端末設定を追加します", false)
    Toggle(SearchExpansion.DORMANT, "休止中のアプリも検索する", "検索対象にAndroidが公開する休止中のアプリを追加し、アプリ情報を開きます", false)
    Toggle(SearchExpansion.SHORTCUTS, "アプリのショートカットも検索する", "検索対象にアプリの操作を追加します。既定のホームとしての許可が必要です", false)
    if (flag(SearchExpansion.SHORTCUTS, false) && !SearchExpansion.shortcutAccess(a) &&
        matches(SearchExpansion.SHORTCUTS, "アプリのショートカットも検索する")) {
        Text("現在のホームではショートカットにアクセスできません", Modifier.padding(Space.s))
    }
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
    Action("folder", "フォルダ", "検索対象に選んだフォルダ内のファイルを追加します",
        if (prefs.contains("folder")) "選択済み" else "未選択") {
        runCatching { picker.launch(null) }.onFailure { message = "ファイル選択画面を開けません" }
    }
    if (message.isNotEmpty()) Text(message, Modifier.padding(Space.m))
    var confirmFolder by remember { mutableStateOf(false) }
    if (prefs.contains("folder") && matches("folder", "フォルダの解除", "検索対象から外します")) {
        TextButton({ confirmFolder = true }) { Text("フォルダの解除", color = MaterialTheme.colorScheme.error) }
    }
    if (confirmFolder) SettingsConfirm("フォルダの解除", "検索対象から外し、アクセス権を手放します。", "解除", { confirmFolder = false }) {
        folder(null)
    }
}
