/**
 * 操作直下に表示するメッセージ。null で非表示、同じ文面でも新しい id なら表示時間を更新する。
 * 判断: 4秒後は onTimeout(id) だけを通知し、表示状態の変更は呼び出し元へ委ねる。
 * 判断: 読み取り猶予はアニメーション倍率で短縮せず、アクセシビリティ設定に応じて延長する。
 * 判断: 警告も情報も liveRegion は Polite とし、読み上げを強制的に中断しない。
 */
package app.rinmado.palette.ui.components

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import app.rinmado.palette.ui.theme.Duration
import app.rinmado.palette.ui.theme.Ease
import app.rinmado.palette.ui.theme.Space
import app.rinmado.palette.ui.theme.Timing
import app.rinmado.palette.ui.theme.motionTween
import app.rinmado.palette.ui.theme.rememberMotionScale
import kotlinx.coroutines.delay

@Composable
fun InlineMessage(
    message: InlineMessageData?,
    onTimeout: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scale = rememberMotionScale()
    val currentOnTimeout by rememberUpdatedState(onTimeout)
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(message?.id, accessibility) {
        if (message != null) {
            val timeout = accessibility?.calculateRecommendedTimeoutMillis(
                originalTimeoutMillis = Timing.inlineMessageMillis,
                containsIcons = false,
                containsText = true,
                containsControls = false,
            ) ?: Timing.inlineMessageMillis
            delay(timeout)
            currentOnTimeout(message.id)
        }
    }
    AnimatedContent(
        targetState = message,
        modifier = modifier,
        transitionSpec = {
            (fadeIn(motionTween(Duration.medium2, Ease.standard, scale)) togetherWith
                fadeOut(motionTween(Duration.medium2, Ease.standard, scale))).using(
                SizeTransform { _, _ -> motionTween(Duration.medium2, Ease.standard, scale) },
            )
        },
        label = "InlineMessage",
    ) { current ->
        if (current != null) {
            val warning = current.kind == InlineMessageKind.Warning
            Surface(
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                shape = MaterialTheme.shapes.small,
                color = if (warning) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = if (warning) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
            ) {
                Text(current.text, Modifier.padding(horizontal = Space.m, vertical = Space.s), style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            Column {}
        }
    }
}

@Preview(name = "Message Light 1", widthDp = 412, fontScale = 1f, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Message Dark 1", widthDp = 412, fontScale = 1f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Message Light 2", widthDp = 412, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Message Dark 2", widthDp = 412, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun InlineMessagePreview() = CatalogPreview {
    InlineMessage(InlineMessageData("information", "設定を保存しました"), {})
    InlineMessage(InlineMessageData("warning", "保存できませんでした", InlineMessageKind.Warning), {})
    InlineMessage(null, {})
}
