package app.rinmado.palette

import android.content.Intent
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import app.rinmado.palette.ui.components.*
import app.rinmado.palette.ui.theme.Space
import kotlinx.coroutines.*

internal fun backupFailure(error: Exception, writing: Boolean): String {
    val action = if (writing) "書き出せませんでした。" else "読み込めませんでした。"
    return action + when {
        error is SettingsBackup.InvalidSettings -> error.message
        writing -> "保存先と空き容量を確認してください"
        else -> "ファイルへのアクセスを確認してください"
    }
}

@Composable
internal fun SettingsState.HelpSettings(board: () -> Unit) {
    var message by remember { mutableStateOf<InlineMessageData?>(null) }
    var pending by remember { mutableStateOf<Map<String, Any>?>(null) }
    var export by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun show(text: String) { message = InlineMessageData(System.nanoTime().toString(), text) }
    fun runAction(action: () -> Unit) {
        runCatching(action).onFailure { show("対応するアプリを開けませんでした") }
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null && uri.scheme == "content") scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val bytes = SettingsBackup.encode(prefs.all)
                    checkNotNull(a.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                }
                show("設定を書き出しました")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { show(backupFailure(e, writing = true)) }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && uri.scheme == "content") scope.launch {
            try {
                pending = withContext(Dispatchers.IO) {
                    checkNotNull(a.contentResolver.openInputStream(uri)).use(SettingsBackup::decode)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { show(backupFailure(e, writing = false)) }
        }
    }
    Action("board.previous3 board.owned", "配置の復旧", "保存済みのウィジェット配置を確認します", click = board)
    Action("JSON", "設定の書き出し", "履歴、フォルダ、配置を除いて保存します") { export = true }
    Action("JSON", "設定の読み込み", "設定ファイルの内容を確認して適用できます") {
        runAction { open.launch(arrayOf("application/json", "text/plain")) }
    }
    InlineMessage(message, { message = null })
    if (export) SettingsConfirm("設定を書き出す",
        "場面の機器名やWi-Fi名、アプリ別の通知設定、別名を含む平文のJSONです。安全な保存先を選んでください。",
        "保存先を選ぶ", { export = false }) { runAction { create.launch("Rinmado.json") } }
    pending?.let { values ->
        fun preview(): SettingsBackup.Preview? {
            val packages = a.home.apps.value?.all()?.mapNotNull { it.icon()?.packageName }?.toSet()
            if (packages.isNullOrEmpty()) return null
            return SettingsBackup.preview(prefs.all, values, packages)
        }
        var plan by remember(values) { mutableStateOf(preview()) }
        val shown = plan
        SettingsConfirm("設定を読み込む",
            shown?.detail ?: "アプリ一覧を取得できません。読み込み後に再確認してください。",
            if (shown == null) "再確認" else "適用", { pending = null }) {
            val fresh = preview()
            if (shown == null || fresh != shown) {
                pending = values
                plan = fresh
                show("設定の適用前に、最新の内容を確認してください")
                return@SettingsConfirm
            }
            try {
                SettingsBackup.restore(prefs, values)
            } catch (e: SettingsBackup.InvalidSettings) {
                show(backupFailure(e, writing = false))
                return@SettingsConfirm
            }
            AppCatalog.invalidate()
            RecommendedWidget.refresh(a)
            if (prefs.getBoolean("notice.enabled", true)) NoticeListener.reconnect(a) else NoticeListener.disconnect()
            a.notices.refresh(a)
            a.changed()
            show("設定を読み込みました")
        }
    }
    if (matches("バージョン", "Rinmado", "キーボードホーム", "Keyboard Home")) {
        val version = remember { a.packageManager.getPackageInfo(a.packageName, 0).versionName }
        Text("Rinmado  $version\nキーボードホーム · Keyboard Home", Modifier.padding(Space.m), style = MaterialTheme.typography.titleMedium)
    }
    var license by remember { mutableStateOf(false) }
    Action("license", "ライセンス", "本体、読み辞書、同梱ライブラリの利用条件を確認できます") { license = true }
    if (license) {
        val text by produceState("読み込み中") {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    listOf("MOZC-LICENSE.txt", "MOZC-DICTIONARY.txt", "THIRD-PARTY.txt").joinToString("\n\n") { file ->
                        a.assets.open(file).bufferedReader().use { it.readText() }
                    }
                }.getOrDefault("利用条件を読み込めませんでした")
            }
        }
        AlertDialog(onDismissRequest = { license = false }, properties = settingsSecure, title = { Text("ライセンス") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Rinmado © 2026 Rinmado contributors\nApache License 2.0")
                TextButton({ runAction { a.launch(Intent(Intent.ACTION_VIEW, "https://www.apache.org/licenses/LICENSE-2.0".toUri())) } }) {
                    Text("ライセンス本文を開く")
                }
                Text("読み辞書は Google Mozc 辞書を加工しています。\n$text")
            } }, confirmButton = { TextButton({ license = false }) { Text("閉じる") } })
    }
    Action("Issues", "不具合を報告", "GitHubを開きます。通知内容は書かないでください") {
        runAction { a.launch(Intent(Intent.ACTION_VIEW, "https://github.com/airmum/rinmado/issues".toUri())) }
    }
}
