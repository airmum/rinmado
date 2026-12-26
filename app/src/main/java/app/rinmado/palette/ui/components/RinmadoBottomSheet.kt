/**
 * 判断: §3 の標準優先と §7 の必須指定に従い、安定版 M3 に収録される ModalBottomSheet のみ限定 OptIn する。
 * 判断: SheetState と表示の有無は呼び出し側が所有し、半開を使う場合は skipPartiallyExpanded = false で生成する。
 * 判断: 内画面は入力ペインの最小幅を残し、既存 Java と同じく boardLeft = true なら情報ペインを左に置く。
 * 判断: 画面幅は現在のウィンドウ構成の実測値を使い、スクリムは全ウィンドウを覆う M3 標準のままとする。
 * 判断: 開閉・ドラッグ・システムのアニメーション倍率は M3 標準に委ね、独自の時間や倍率を二重適用しない。
 * 判断: 出所はプラットフォーム慣習と Rinmado 固有の Fold 情報ペイン配置であり、背後の保存・取消は外部で行う。
 * 判断: Preview は初期状態を半開・全開に直接設定し、起動アニメーションを待たず比較できるようにする。
 */
package app.rinmado.palette.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.SecureFlagPolicy
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RinmadoBottomSheet(
    sheetState: SheetState,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    isTwoPane: Boolean = false,
    boardLeft: Boolean = true,
    availableWidth: Dp = LocalConfiguration.current.screenWidthDp.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val windowWidth = availableWidth
    require(windowWidth > Size.zero)
    val paneWidth = if (isTwoPane) {
        require(windowWidth > Size.inputPaneMinimum)
        minOf(windowWidth / 2, windowWidth - Size.inputPaneMinimum)
    } else windowWidth
    val xOffset = when {
        !isTwoPane -> Size.zero
        boardLeft -> -((windowWidth - paneWidth) / 2)
        else -> (windowWidth - paneWidth) / 2
    }
    ModalBottomSheet(
        properties = ModalBottomSheetProperties(securePolicy = SecureFlagPolicy.SecureOn),
        sheetState = sheetState,
        onDismissRequest = onDismissRequest,
        modifier = modifier.absoluteOffset(x = xOffset),
        sheetMaxWidth = minOf(Size.sheetWidth, paneWidth),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        content()
    }
}

class SheetExpandedPreviewProvider : PreviewParameterProvider<Boolean> {
    override val values: Sequence<Boolean> = sequenceOf(false, true)
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview(name = "Light · 1.0", fontScale = 1f)
@Preview(name = "Light · 2.0", fontScale = 2f)
@Preview(name = "Dark · 1.0", fontScale = 1f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Dark · 2.0", fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun RinmadoBottomSheetPreview(@PreviewParameter(SheetExpandedPreviewProvider::class) expanded: Boolean) {
    CatalogPreview {
        val density = LocalDensity.current
        // Preview only: no running animation is needed to expose either catalog state.
        val state = remember(expanded, density) {
            SheetState(
                skipPartiallyExpanded = expanded,
                positionalThreshold = { with(density) { Size.touch.toPx() } },
                velocityThreshold = { with(density) { Size.touch.toPx() } },
                initialValue = if (expanded) SheetValue.Expanded else SheetValue.PartiallyExpanded,
            )
        }
        RinmadoBottomSheet(sheetState = state, onDismissRequest = {}) {
            Column(
                modifier = Modifier.fillMaxWidth().fillMaxHeight().verticalScroll(rememberScrollState())
                    .padding(Space.m),
                verticalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                Text("ホームを編集", style = MaterialTheme.typography.titleLarge)
                listOf("時計", "ウィジェットの配置", "おすすめの件数と列数", "壁紙", "設定へ").forEach { title ->
                    SettingRow(SettingItem(title, kind = SettingRowKind.Choice), onClick = {})
                }
                TextButton(onClick = {}, modifier = Modifier.heightIn(min = Size.touch)) { Text("完了") }
                TextButton(onClick = {}, modifier = Modifier.heightIn(min = Size.touch)) { Text("取消") }
            }
        }
    }
}
