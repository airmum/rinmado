/**
 * 判断: 単一選択・複数選択とも選択中の値を外へ返し、「適用」で確定する。
 * 判断: 無効な選択肢は表示を残すが操作不可とし、選択状態と取消時の復元は呼び出し側が所有する。
 * 判断: 出所はプラットフォーム慣習で、長い説明は折り返し、選択肢領域のみをスクロールする。
 */
package app.rinmado.palette.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import app.rinmado.palette.ui.theme.Alpha
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space

@Composable
fun ChoiceDialog(
    title: String,
    options: List<ChoiceOption>,
    selectedIds: Set<String>,
    mode: ChoiceMode,
    onSelectionChange: (Set<String>) -> Unit,
    onConfirm: () -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    confirmEnabled: Boolean = true,
    properties: DialogProperties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
    trailing: (@Composable (ChoiceOption) -> Unit)? = null,
) {
    val feedback = LocalHapticFeedback.current
    AlertDialog(
        properties = properties,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        title = { Text(title) },
        text = {
            val selectionGroup = if (mode == ChoiceMode.Single) Modifier.selectableGroup() else Modifier
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = Size.dialogContentHeight)
                    .verticalScroll(rememberScrollState()).then(selectionGroup),
            ) {
                options.forEach { option ->
                    val selected = option.id in selectedIds
                    val selectionAction = if (mode == ChoiceMode.Single) {
                        Modifier.selectable(
                            selected = selected,
                            enabled = option.enabled,
                            role = Role.RadioButton,
                            onClick = { onSelectionChange(setOf(option.id)) },
                        )
                    } else {
                        Modifier.toggleable(
                            value = selected,
                            enabled = option.enabled,
                            role = Role.Checkbox,
                            onValueChange = { checked ->
                                feedback.performHapticFeedback(if (checked) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                                onSelectionChange(if (checked) selectedIds + option.id else selectedIds - option.id)
                            },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = Size.touch)
                            .then(selectionAction).padding(vertical = Space.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Space.s),
                    ) {
                        when (mode) {
                            ChoiceMode.Single -> RadioButton(selected, onClick = null, enabled = option.enabled)
                            ChoiceMode.Multiple -> Checkbox(selected, onCheckedChange = null, enabled = option.enabled)
                        }
                        val alpha = if (option.enabled) 1f else Alpha.disabled
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                            Text(
                                option.label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                            )
                            if (option.description.isNotEmpty()) {
                                Text(
                                    option.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                                )
                            }
                        }
                        trailing?.invoke(option)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, enabled = confirmEnabled, modifier = Modifier.heightIn(min = Size.touch)) {
                Text("適用")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest, modifier = Modifier.heightIn(min = Size.touch)) {
                Text("取消")
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = Size.zero,
    )
}

class ChoiceModePreviewProvider : PreviewParameterProvider<ChoiceMode> {
    override val values: Sequence<ChoiceMode> = sequenceOf(ChoiceMode.Single, ChoiceMode.Multiple)
}

@Preview(name = "Light · 1.0", fontScale = 1f)
@Preview(name = "Light · 2.0", fontScale = 2f)
@Preview(name = "Dark · 1.0", fontScale = 1f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Dark · 2.0", fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun ChoiceDialogPreview(@PreviewParameter(ChoiceModePreviewProvider::class) mode: ChoiceMode) {
    CatalogPreview {
        ChoiceDialog(
            title = if (mode == ChoiceMode.Single) "配色" else "通知",
            options = if (mode == ChoiceMode.Single) {
                listOf(
                    ChoiceOption("dynamic", "端末の色に合わせる（既定）"),
                    ChoiceOption("brand", "Rinmado ブルー"),
                    ChoiceOption("light", "ライト", enabled = false),
                    ChoiceOption("dark", "ダーク"),
                )
            } else {
                listOf(
                    ChoiceOption("bank", "銀行", "ログインの確認"),
                    ChoiceOption("delivery", "配送", "14〜16 時にお届け"),
                    ChoiceOption("message", "メッセージ", "集合は 10 時に変更", enabled = false),
                )
            },
            selectedIds = if (mode == ChoiceMode.Single) setOf("dynamic") else setOf("bank", "message"),
            mode = mode,
            onSelectionChange = {},
            onConfirm = {},
            onDismissRequest = {},
        )
    }
}
