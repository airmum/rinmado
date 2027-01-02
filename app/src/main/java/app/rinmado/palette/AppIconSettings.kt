package app.rinmado.palette

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import app.rinmado.palette.ui.components.*
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val colorLabels = listOf("原画", "テーマ色", "グレー")
private val shapeLabels = listOf("端末形", "円", "角丸", "四角")
private fun IconStyle.summary() = "${if (pack.isEmpty()) "標準アイコン" else "アイコンパック"}・${colorLabels[color]}・${shapeLabels[shape]}"
private data class PackStatus(val loading: Boolean = true, val index: IconPacks.Index? = null)

@Composable
internal fun SettingsState.AppIconSettings() {
    val current = LocalIconStyle.current
    var open by remember { mutableStateOf(false) }
    Action("icon iconPack 色 形 原画 テーマ色 グレー 端末形 円 角丸 四角 パック 個別", "アプリアイコン",
        "標準・パック、色と形を見本で確認できます", current.summary()) { open = true }
    if (!open) return
    var draftChoice by remember { mutableStateOf(current) }
    // Keep edits across package/theme invalidation; only the rendering context follows current state.
    val draft = draftChoice.copy(ink = current.ink, paper = current.paper, epoch = current.epoch)
    val packs by produceState<List<IconPacks.Pack>?>(null, current.epoch) {
        value = withContext(Dispatchers.IO) { runCatching { IconPacks.installed(a) }.getOrDefault(emptyList()) }
    }
    val status by produceState(PackStatus(), draft.pack, current.epoch) {
        value = PackStatus()
        value = if (draft.pack.isEmpty()) PackStatus(false) else withContext(Dispatchers.IO) {
            PackStatus(false, IconPacks.index(a, draft.pack))
        }
    }
    val examples = remember(apps, status.index) {
        val candidates = apps.filter { it.kind() == DeviceIndex.Kind.APP && it.icon() != null }
        candidates.sortedByDescending { it.icon().flattenToShortString() in status.index?.icons.orEmpty() }.take(3)
    }
    val packChoices = listOf(IconPacks.Pack("", "標準アイコン")) + packs.orEmpty() +
        if (draft.pack.isNotEmpty() && packs?.none { it.id == draft.pack } == true)
            listOf(IconPacks.Pack(draft.pack, "見つからないパック（${draft.pack}）")) else emptyList()
    val dismiss = { open = false }
    AlertDialog(onDismissRequest = dismiss, properties = settingsSecure,
        title = { Text("アプリアイコン") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                Text("現在：${current.summary()}", style = MaterialTheme.typography.labelMedium)
                ComponentPanel(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                        Text("ホームの見本", style = MaterialTheme.typography.labelMedium)
                        IconExamples(examples, draft)
                        examples.firstOrNull()?.let { sample ->
                            Text("一覧の見本", style = MaterialTheme.typography.labelMedium)
                            ComponentPanel(Modifier.fillMaxWidth(), role = SurfaceRole.Content) {
                                CompositionLocalProvider(LocalIconStyle provides draft) {
                                    Row(Modifier.padding(Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(Size.appIcon)) { EntryIcon(sample) }
                                        Text(sample.title(), Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                        Text(draft.summary(), style = MaterialTheme.typography.labelMedium)
                    }
                }
                SettingsChoice("アイコンの提供元", "ADW / Nova 互換の静的対応表に対応します。Galaxy Themes、動く時計・カレンダーは対象外です",
                    packChoices.map { it.label }, packChoices.indexOfFirst { it.id == draft.pack }.coerceAtLeast(0)) {
                    draftChoice = draft.copy(pack = packChoices[it].id)
                }
                when {
                    packs == null -> Text("インストール済みパックを確認中…")
                    draft.pack.isNotEmpty() && status.loading -> Text("パックの対応表を確認中…")
                    draft.pack.isNotEmpty() && status.index == null -> Text("このパックを読み込めません。標準アイコンに色と形を適用して表示します。選択は保持されます。")
                    draft.pack.isNotEmpty() -> {
                        val matched = apps.count { it.icon()?.flattenToShortString() in status.index!!.icons }
                        Text("対応表：端末のアプリ $matched 件 / ${apps.count { it.kind() == DeviceIndex.Kind.APP }} 件。未収録・読めない画像は標準アイコンで表示します。")
                    }
                    packs!!.isEmpty() -> Text("互換パックはインストールされていません")
                }
                SettingsChoice("色", "単色レイヤーがない場合、テーマ色は明暗を保つグレーになります",
                    colorLabels, draft.color) { draftChoice = draft.copy(color = it) }
                SettingsChoice("形", "「端末形」は元の形を保ちます。標準は原画・端末形です", shapeLabels, draft.shape) { draftChoice = draft.copy(shape = it) }
                Text("個別設定 ${draft.overrides.size} 件。アプリを長押しすると原画への変更やパック内の選び直しができます。通知の発信元は原画で表示します。")
                if (draft.overrides.isNotEmpty()) TextButton({ draftChoice = draft.copy(overrides = emptyMap()) }) { Text("個別設定をすべて全体に合わせる") }
                TextButton({ draftChoice = current.copy(color = 0, shape = 0, pack = "", overrides = emptyMap()) }) {
                    Text("すべて標準に戻す")
                }
                if (draft != current) Text("未適用の変更があります。取消で元に戻ります。", style = MaterialTheme.typography.labelMedium)
            }
        },
        confirmButton = { ComponentAction("適用", { draft.save(a); dismiss() }, role = ActionRole.Primary, enabled = draft != current) },
        dismissButton = { ComponentAction("取消", dismiss) })
}

@Composable
private fun IconExamples(examples: List<DeviceIndex.Entry>, style: IconStyle) {
    if (examples.isEmpty()) Text("表示できるアプリがありません")
    CompositionLocalProvider(LocalIconStyle provides style) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            for (entry in examples) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(Size.appIcon)) { EntryIcon(entry) }
                Text(entry.title(), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                if (entry.icon().flattenToShortString() in style.overrides)
                    Text("個別設定", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** A resource name changes the picture only; the entry and launch ComponentName never change. */
@Composable
internal fun IconResourcePicker(entry: DeviceIndex.Entry, style: IconStyle, dismiss: () -> Unit, apply: (String) -> Unit) {
    val context = LocalContext.current
    val names by produceState<List<String>?>(null, style.pack, style.epoch) {
        value = withContext(Dispatchers.IO) { IconPacks.index(context, style.pack)?.icons?.values?.distinct()?.sorted().orEmpty() }
    }
    var filter by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = dismiss, properties = settingsSecure, title = { Text("${entry.title()}のアイコン") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                Text("選択中のパックから画像を選びます。起動先は変わりません。")
                selected?.let { name -> IconExamples(listOf(entry), style.change(entry.icon(), "${style.pack}:$name")) }
                OutlinedTextField(filter, { filter = it.take(128) }, label = { Text("画像名で検索") }, singleLine = true)
                when {
                    names == null -> Text("読み込み中…")
                    names!!.isEmpty() -> Text("選べる画像がありません。パックが利用できるか確認してください。")
                    else -> {
                        val matches = remember(names, filter) { names!!.filter { it.contains(filter, true) } }
                        Text("${matches.size} 件${if (matches.size > 200) "（先頭200件。検索で絞れます）" else ""}", style = MaterialTheme.typography.labelSmall)
                        LazyColumn(Modifier.heightIn(max = Size.dialogContentHeight)) {
                            items(matches.take(200), key = { it }) { name ->
                                ListItem(modifier = Modifier.selectable(selected = selected == name, role = Role.RadioButton, onClick = { selected = name }), headlineContent = { Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                    leadingContent = {
                                        CompositionLocalProvider(LocalIconStyle provides style.change(entry.icon(), "${style.pack}:$name")) {
                                            Box(Modifier.size(Size.appIcon)) { EntryIcon(entry) }
                                        }
                                    }, trailingContent = {
                                        RadioButton(selected == name, null)
                                    })
                            }
                        }
                    }
                }
            }
        }, confirmButton = { ComponentAction("適用", { selected?.let { apply("${style.pack}:$it") } },
            role = ActionRole.Primary, enabled = selected != null) },
        dismissButton = { ComponentAction("取消", dismiss) })
}
