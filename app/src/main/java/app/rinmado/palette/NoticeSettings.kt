package app.rinmado.palette

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import app.rinmado.palette.ui.components.*
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space

@Composable
internal fun SettingsState.NoticeSettings() {
    var showLevels by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<InlineMessageData?>(null) }
    val state by a.notices.state.collectAsState()
    Toggle(NoticeListener.ENABLED, "ホームに通知を表示", "待機中の入力帯に新しい通知を表示します。", true) { enabled ->
        update {
            putBoolean(NoticeListener.ENABLED, enabled)
            if (!enabled && flag(NoticeLearning.ENABLED, false)) NoticeLearning.reset(prefs, this)
        }
        if (enabled) NoticeListener.reconnect(a) else NoticeListener.disconnect()
        a.notices.refresh(a)
    }
    Toggle("libraryBadges", "アプリ一覧に通知件数を表示", "表示を許可した通知の件数をアプリアイコンに表示します。", false)
    Action("通知アクセス", "通知へのアクセス", "Androidの設定で通知の読み取りを許可します。",
        if (state.permitted) "許可済み" else "未許可") {
        if (!requestNoticeAccess(a)) failure = InlineMessageData(System.nanoTime().toString(),
            "設定を開けませんでした", InlineMessageKind.Warning)
    }
    InlineMessage(failure, { failure = null })
    Toggle(NoticeListener.BODY, "通知の本文を表示", "オフにすると名前だけを表示します。アプリ別の設定は残ります。", true) { show ->
        update { putBoolean(NoticeListener.BODY, show) }
        a.notices.refresh(a)
    }
    Action(NoticeListener.LEVEL, "アプリ別の通知表示", "アプリごとに通知の内容をどこまで表示するか選べます。") {
        showLevels = true
    }
    Toggle(NoticeListener.AUTO, "新しいアプリの本文も表示", "オンで新しいアプリの本文も表示し、オフで通知を出しません。", true)
    Toggle(NoticeListener.ADVANCE, "帯の自動送り", "複数の通知を6秒ごとに送り、ひと巡りで止めます。", true) { enabled ->
        update { putBoolean(NoticeListener.ADVANCE, enabled) }
        a.notices.refresh(a)
    }
    Toggle(NoticeListener.SHOW_MUTED, "通知ミュート中も表示", "端末でミュートした通知もホームに表示します。", false) { enabled ->
        update { putBoolean(NoticeListener.SHOW_MUTED, enabled) }
        a.notices.refresh(a)
    }
    Toggle(NoticeLearning.ENABLED, "よく開く通知を優先",
        "ホームに戻ると、同じ重要度の通知はよく開くアプリから帯に表示します。新着は先頭、一覧は新着順です。" +
            "通知からアプリを開けたときだけ、端末内に回数と日付を記録します。オフにすると記録を消去します。", false) { learn ->
        update {
            putBoolean(NoticeLearning.ENABLED, learn)
            if (!learn) NoticeLearning.reset(prefs, this)
        }
        a.notices.refresh(a)
    }
    if (flag(NoticeLearning.ENABLED, false)) {
        Action("通知の優先順位", "通知の学習をリセット", "通知を開いた記録だけを消去し、学習を続けます。") {
            confirmReset = true
        }
        if (confirmReset) SettingsConfirm("通知の学習をリセット", "通知とアプリ別の表示設定は残ります。",
            "リセット", { confirmReset = false }, destructive = true) {
            update { NoticeLearning.reset(prefs, this) }
            a.notices.refresh(a)
            a.say("通知の学習をリセットしました")
        }
    }
    if (showLevels) {
        val labels = remember(apps) {
            apps.filter { it.kind() == DeviceIndex.Kind.APP }.associate { it.icon().packageName to it.title() }
        }
        NoticeLevels(labels, onDismiss = { showLevels = false })
    }
}

private val levelNames = listOf("出さない", "名前だけ", "本文も")

@Composable
private fun SettingsState.NoticeLevels(labels: Map<String, String>, onDismiss: () -> Unit) {
    var filter by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<String?>(null) }
    val changes = remember(labels) { mutableStateMapOf<String, Int>() }
    fun current(pkg: String) = changes[pkg] ?: NoticeListener.level(prefs, pkg)
    val visible = labels.keys.filter { pkg ->
        labels.getValue(pkg).contains(filter, true) || pkg.contains(filter, true)
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(
        securePolicy = SecureFlagPolicy.SecureOn, usePlatformDefaultWidth = false)) {
        Surface(Modifier.widthIn(max = Size.sheetWidth).fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = Space.m),
                verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                Text("アプリ別の通知表示", style = MaterialTheme.typography.titleLarge)
                Text(if (prefs.getBoolean(NoticeListener.BODY, true)) "認証コードが届くアプリは「名前だけ」が安全です。"
                    else "本文表示は全体でオフです。オンにすると下の設定が適用されます。",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.xxs)) {
                    for (level in 2 downTo 0) {
                        OutlinedButton(modifier = Modifier.weight(1f), enabled = labels.isNotEmpty(),
                            contentPadding = PaddingValues(Space.xxs), onClick = {
                                changes.clear()
                                labels.keys.forEach { pkg ->
                                    if (NoticeListener.level(prefs, pkg) != level) changes[pkg] = level
                                }
                            }) { Text("すべて" + levelNames[level], style = MaterialTheme.typography.labelMedium) }
                    }
                }
                OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("アプリを検索") })
                LazyColumn(Modifier.weight(1f)) {
                    if (visible.isEmpty()) item { Text("該当するアプリはありません") }
                    items(visible, key = { it }) { pkg ->
                        val level = current(pkg)
                        val name = labels.getValue(pkg)
                        Row(Modifier.fillMaxWidth().heightIn(min = Size.settingRow).clickable { target = pkg }
                            .padding(vertical = Space.xs), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                            Column(Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.bodyLarge)
                                Text(levelNames[level], style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                            Surface(Modifier.weight(1f), color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = MaterialTheme.shapes.small) {
                                Text(when (level) {
                                    2 -> "$name · 新着のお知らせ"
                                    1 -> name
                                    else -> "非表示"
                                }, Modifier.padding(Space.xs), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    Button(enabled = changes.isNotEmpty(), onClick = {
                        update {
                            changes.forEach { (pkg, level) ->
                                putInt(NoticeListener.LEVEL + pkg, level)
                                if (level == 0 && flag(NoticeLearning.ENABLED, false))
                                    NoticeLearning.forget(this, pkg)
                            }
                        }
                        a.notices.refresh(a)
                        onDismiss()
                    }) { Text("適用") }
                }
            }
        }
    }
    target?.takeIf { it in labels }?.let { pkg ->
        var selected by remember(pkg) { mutableStateOf(setOf(current(pkg).toString())) }
        ChoiceDialog(labels.getValue(pkg), levelNames.mapIndexed { index, name ->
            ChoiceOption(index.toString(), name, if (index == 2) "非公開の通知や認証コードも表示します。" else "")
        }, selected, ChoiceMode.Single, { selected = it }, onConfirm = {
            val value = selected.single().toInt()
            if (value == NoticeListener.level(prefs, pkg)) changes.remove(pkg) else changes[pkg] = value
            target = null
        }, onDismissRequest = { target = null })
    }
}
