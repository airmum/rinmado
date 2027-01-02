/**
 * 判断: M3 の慣習に従い、トグルは行全体を単一の Switch 操作として公開する。
 * 判断: 高さは最小値とし、説明と現在値は省略せず倍率 2.0 で折り返す。
 * 判断: 本部品の出所はプラットフォーム慣習であり、設定値の保存は呼び出し側に任せる。
 */
package app.rinmado.palette.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.tooling.preview.Preview
import app.rinmado.palette.ui.theme.Alpha
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space

// Width of the panel containing rows, which can be narrower than the window on a foldable.
internal val LocalSettingPaneWidth = compositionLocalOf<Dp?> { null }

@Composable
fun SettingRow(
    item: SettingItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onCheckedChange: (Boolean) -> Unit = {},
) {
    val feedback = LocalHapticFeedback.current
    val enabledAlpha = if (item.enabled) 1f else Alpha.disabled
    val primaryText = MaterialTheme.colorScheme.onSurface.copy(alpha = enabledAlpha)
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = enabledAlpha)
    val action = if (item.kind == SettingRowKind.Toggle) {
        Modifier.toggleable(
            value = item.checked,
            enabled = item.enabled,
            role = Role.Switch,
            onValueChange = {
                feedback.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                onCheckedChange(it)
            },
        )
    } else {
        Modifier.clickable(enabled = item.enabled, role = Role.Button, onClick = onClick)
    }
    val density = LocalDensity.current
    val paneWidth = LocalSettingPaneWidth.current ?: with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    val stacked = paneWidth < Size.settingsStackedWidth || density.fontScale >= 1.3f
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = Size.settingRow)
            .componentFace(SurfaceRole.Content).then(action).padding(horizontal = Space.m, vertical = Space.s),
        horizontalArrangement = Arrangement.spacedBy(Space.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
            Text(item.title, style = MaterialTheme.typography.titleMedium, color = primaryText)
            if (item.description.isNotEmpty()) {
                Text(item.description, style = MaterialTheme.typography.bodyMedium, color = secondaryText)
            }
            if (stacked && item.kind == SettingRowKind.Choice && item.value.isNotEmpty()) {
                Text(item.value, style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = enabledAlpha))
            }
        }
        when (item.kind) {
            SettingRowKind.Toggle -> Switch(
                checked = item.checked,
                onCheckedChange = null,
                enabled = item.enabled,
            )
            SettingRowKind.Choice -> {
                if (!stacked && item.value.isNotEmpty()) {
                    Text(
                        item.value,
                        modifier = Modifier.weight(0.7f),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = enabledAlpha),
                        textAlign = TextAlign.End,
                    )
                }
                RowChevron(secondaryText)
            }
            SettingRowKind.Plain -> RowChevron(secondaryText)
        }
    }
}

@Composable
private fun RowChevron(color: androidx.compose.ui.graphics.Color) {
    Canvas(Modifier.size(Size.icon)) {
        val start = Offset(size.width / 3f, size.height / 4f)
        val middle = Offset(size.width * 2f / 3f, size.height / 2f)
        val end = Offset(size.width / 3f, size.height * 3f / 4f)
        drawLine(color, start, middle, strokeWidth = Size.outline.toPx())
        drawLine(color, middle, end, strokeWidth = Size.outline.toPx())
    }
}

@Preview(name = "Light · 1.0", fontScale = 1f, showBackground = true)
@Preview(name = "Light · 2.0", fontScale = 2f, showBackground = true)
@Preview(name = "Dark · 1.0", fontScale = 1f, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Dark · 2.0", fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
internal fun SettingRowPreview() {
    CatalogPreview {
        SettingRow(SettingItem("入力と検索"), onClick = {})
        SettingRow(SettingItem("帯の自動送り", kind = SettingRowKind.Toggle, checked = true), onClick = {})
        SettingRow(SettingItem("帯の自動送り", kind = SettingRowKind.Toggle, checked = false), onClick = {})
        SettingRow(SettingItem("配色", kind = SettingRowKind.Choice, value = "端末の色に合わせる（既定）"), onClick = {})
        SettingRow(SettingItem("配色", kind = SettingRowKind.Choice, value = "Rinmado ブルー", enabled = false), onClick = {})
        SettingRow(SettingItem("帯の自動送り", kind = SettingRowKind.Toggle, checked = true, enabled = false), onClick = {})
        SettingRow(SettingItem("アプリ別の表示", description = "銀行 · ログインの確認", enabled = false), onClick = {})
    }
}
