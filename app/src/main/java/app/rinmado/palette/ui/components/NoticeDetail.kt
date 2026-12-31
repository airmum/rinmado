/**
 * 判断: 設定に従った本文だけを受け取り、本文の再取得・解除判定・通知再照合は呼び出し側の責務とする。
 * 判断: Compose 1.10で安定化したsharedBoundsを同一keyで接続し、画面間の位置・寸法を連続させる。
 * 判断: 予測型バックの進捗と画面可視性はホストが保持し、部品にBackHandlerや画面遷移状態を持たせない。
 * 判断: 本文を表示しない設定は1タップで変更要求を返すが、非表示の本文を部品内で復元しない。
 * 判断: 終了済みでは本文を残さず操作を無効化し、閉じる操作だけを維持する。
 * 判断: fontScale 2.0でもボタン文言が欠けないよう、主要操作は下部に縦配置する。
 */
package app.rinmado.palette.ui.components

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import app.rinmado.palette.ui.theme.Duration
import app.rinmado.palette.ui.theme.Ease
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space
import app.rinmado.palette.ui.theme.motionTween
import app.rinmado.palette.ui.theme.rememberMotionScale

/**
 * ホーム上のNoticeStripとNoticeDetailだけに同じkeyを付け、同じSharedTransitionLayout内に配置する。
 * 別ウィンドウのシート内NoticeCardには接続せず、その場で展開する。
 * animatedVisibilityScopeはホストのAnimatedContent/AnimatedVisibilityから渡す。
 * openingは遷移先が詳細ならtrueとし、退出側・進入側の両方へ同じ値を渡す。
 * boundsTransformは位置とサイズを同時に補間する。予測型バックの進捗制御はホストが担う。
 */
@Composable
fun Modifier.noticeContainerTransform(
    key: Any,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    opening: Boolean,
): Modifier {
    val scale = rememberMotionScale()
    val duration = if (opening) Duration.long1 else Duration.medium4
    val easing = if (opening) Ease.emphasizedDecelerate else Ease.emphasizedAccelerate
    return with(sharedTransitionScope) {
        this@noticeContainerTransform.sharedBounds(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = animatedVisibilityScope,
            enter = fadeIn(motionTween(duration, easing, scale)),
            exit = fadeOut(motionTween(duration, easing, scale)),
            boundsTransform = BoundsTransform { _, _ -> motionTween(duration, easing, scale) },
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
        )
    }
}


@Composable
fun NoticeDetail(
    notice: NoticeData,
    ended: Boolean,
    onSettings: () -> Unit,
    onOpenApp: () -> Unit,
    onDismiss: () -> Unit,
    onClose: () -> Unit,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {},
) {
    val feedback = LocalHapticFeedback.current
    val scale = rememberMotionScale()
    Surface(modifier.fillMaxWidth().animateContentSize(motionTween(Duration.medium2, Ease.standard, scale)),
        shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(horizontal = Space.m, vertical = Space.s),
            verticalArrangement = Arrangement.spacedBy(Space.s)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Box(Modifier.size(Size.cardIcon), contentAlignment = Alignment.Center) { icon() }
                Column(Modifier.weight(1f)) {
                    Text(notice.appName, style = MaterialTheme.typography.labelMedium)
                    Text(notice.timeLabel, style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onClose, modifier = Modifier.size(Size.touch)) {
                    Text("×", Modifier.semantics { contentDescription = "閉じる" })
                }
            }
            if (ended) {
                Text("終了済み", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                if (notice.title.isNotBlank()) Text(notice.title, style = MaterialTheme.typography.titleMedium)
                Text(notice.body, style = MaterialTheme.typography.bodyLarge,
                    color = if (notice.bodyHidden) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                if (notice.bodyHidden) {
                    TextButton(onClick = onSettings, modifier = Modifier.align(Alignment.End)) { Text("設定") }
                }
            }
            if (!ended) {
                Button(onClick = onOpenApp, elevation = null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = Size.touch)) {
                    Text("元アプリで開く")
                }
                actions()
                OutlinedButton(onClick = { feedback.performHapticFeedback(HapticFeedbackType.Confirm); onDismiss() },
                    enabled = notice.dismissible,
                    modifier = Modifier.fillMaxWidth().heightIn(min = Size.touch),
                    border = BorderStroke(Size.outline, MaterialTheme.colorScheme.outline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Text("この通知を消す")
                }
            }
        }
    }
}

@Preview(name = "Light 1.0", showBackground = true)
@Preview(name = "Dark 1.0", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Light 2.0", fontScale = 2f, showBackground = true)
@Preview(name = "Dark 2.0", uiMode = Configuration.UI_MODE_NIGHT_YES, fontScale = 2f, showBackground = true)
@Composable
internal fun NoticeDetailPreview() = CatalogPreview {
    val notice = NoticeData("bank", "銀行", "2分前", "ログインの確認", "新しい端末からログインしました。",
        "新しい端末からログインしました。心当たりがない場合は、アプリの窓口へ連絡してください。")
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        NoticeDetail(notice, false, {}, {}, {}, {}, { CatalogIcon() })
        NoticeDetail(notice, true, {}, {}, {}, {}, { CatalogIcon() })
        NoticeTransformPreview(notice)
    }
}

/** インタラクティブPreviewでホームの通知帯を開く/閉じると同一keyのbounds連続性を確認できる。 */
@Composable
private fun NoticeTransformPreview(notice: NoticeData) {
    var detailed by remember { mutableStateOf(false) }
    val scale = rememberMotionScale()
    SharedTransitionLayout {
        val sharedScope = this
        AnimatedContent(targetState = detailed, label = "notice-container-preview", transitionSpec = {
            val duration = if (targetState) Duration.long1 else Duration.medium4
            val ease = if (targetState) Ease.emphasizedDecelerate else Ease.emphasizedAccelerate
            (fadeIn(motionTween(duration, ease, scale)) togetherWith fadeOut(motionTween(duration, ease, scale)))
                .using(SizeTransform { _, _ -> motionTween(duration, ease, scale) })
        }) { showDetail ->
            val bounds = Modifier.noticeContainerTransform(notice.id, sharedScope, this, opening = detailed)
            if (showDetail) NoticeDetail(notice, false, {}, {}, {}, { detailed = false }, { CatalogIcon() }, bounds)
            else NoticeStrip(listOf(notice), 0L, NoticeStripState(0L), {}, { detailed = true }, {},
                icon = { CatalogIcon() }, talkBackEnabled = false, modifier = bounds, screenActive = false)
        }
    }
}
