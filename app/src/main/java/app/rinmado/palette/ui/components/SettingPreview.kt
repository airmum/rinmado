/**
 * 判断: 実寸の preview と設定行を同じ外部状態から描き、縮小・値の複製・内部保存を行わない。
 * 選択ダイアログで保存した値をそのまま表示する。
 * 判断: 出所はプラットフォーム慣習で、内容に応じて高さを伸ばしプレビューを設定行の直上に置く。
 */
package app.rinmado.palette.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space

@Composable
fun SettingPreview(
    modifier: Modifier = Modifier,
    preview: @Composable () -> Unit,
    settings: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
            shadowElevation = Size.zero,
            tonalElevation = Size.zero,
        ) {
            Box(Modifier.fillMaxWidth()) { preview() }
        }
        settings()
    }
}

@Preview(name = "Light · 1.0", fontScale = 1f, showBackground = true)
@Preview(name = "Light · 2.0", fontScale = 2f, showBackground = true)
@Preview(name = "Dark · 1.0", fontScale = 1f, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Dark · 2.0", fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
internal fun SettingPreviewPreview() {
    CatalogPreview {
        SettingPreview(
            preview = {
                Text(
                    "銀行 · ログインの確認",
                    modifier = Modifier.padding(Space.m),
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            settings = {
                SettingRow(SettingItem("アプリ別の表示", kind = SettingRowKind.Choice), onClick = {})
            },
        )
    }
}
