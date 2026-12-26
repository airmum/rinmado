/**
 * 部品カタログ専用の表示土台。
 * 判断: Preview は端末壁紙に依存しない Brand 配色を使い、ライト/ダークは各 @Preview の uiMode に従う。
 * 判断: アイコンはダミー図形。本番は呼び出し元が端末の adaptive icon 処理済み画像を渡す。
 */
package app.rinmado.palette.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import app.rinmado.palette.ui.theme.Palette
import app.rinmado.palette.ui.theme.RinmadoTheme
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space

@Composable
internal fun CatalogPreview(content: @Composable () -> Unit) {
    RinmadoTheme(palette = Palette.Brand) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().padding(Space.m)) { content() }
        }
    }
}

@Composable
internal fun CatalogIcon(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier.size(Size.appIcon)) {
        val inset = Size.outline.toPx()
        drawCircle(color, size.minDimension / 2f - inset, style = Stroke(inset))
        drawCircle(color, Size.iconSmall.toPx() / 2f, center = Offset(size.width / 2f, size.height / 2f))
    }
}
