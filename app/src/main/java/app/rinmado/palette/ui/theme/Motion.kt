package app.rinmado.palette.ui.theme

import android.animation.ValueAnimator
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext

/** 指示書 §6.6 のモーショントークン。画面コードは tween(数値) を直接書かず、ここの値を使う。 */
object Duration {
    const val short1 = 50
    const val short2 = 100
    const val short3 = 150
    const val short4 = 200
    const val medium1 = 250
    const val medium2 = 300
    const val medium3 = 350
    const val medium4 = 400
    const val long1 = 450
    const val long2 = 500
    const val long3 = 550
    const val long4 = 600
}

object Ease {
    val emphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val emphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
    val standard: Easing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
    val standardDecelerate: Easing = CubicBezierEasing(0.0f, 0.0f, 0.0f, 1.0f)
    val standardAccelerate: Easing = CubicBezierEasing(0.3f, 0.0f, 1.0f, 1.0f)
}

// Model the key face only. Its hit target and the timing of the input never move.
internal fun keyDepth(feel: Int) = when (feel) { 0 -> .975f; 2 -> .89f; else -> .94f }
internal fun keyReturn(feel: Int): FiniteAnimationSpec<Float> = when {
    !ValueAnimator.areAnimatorsEnabled() -> snap()
    feel == 0 -> spring(dampingRatio = .86f, stiffness = 2209f)
    feel == 2 -> spring(dampingRatio = .48f, stiffness = 576f)
    else -> spring(dampingRatio = .61f, stiffness = 1225f)
}

/** ウィジェットのドラッグ後スナップ。 */
fun <T> dragSpring(): FiniteAnimationSpec<T> =
    if (!ValueAnimator.areAnimatorsEnabled()) snap() else spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)

/**
 * 端末の「アニメーションを減らす」（ANIMATOR_DURATION_SCALE）が 0 かどうか。
 * 返り値は 0f（アニメーション無効）か 1f（有効）の 2 値。
 *
 * 時間の倍率そのものは返さない。Compose は MotionDurationScale を通じてシステム倍率を既に適用するため、
 * 自前で掛けると二重適用になる（Codex 監査 2026-12-22 の指摘）。
 * この値は「自動送りをしてよいか」のような可否判定にだけ使う。設定変更は ContentObserver で追従する。
 */
internal val LocalMotionEnabled = compositionLocalOf<State<Float>?> { null }

@Composable
fun rememberMotionScale(): Float = (LocalMotionEnabled.current ?: rememberMotionEnabled()).value

// One observer per theme tree. Nested previews share the parent state.
@Composable
internal fun rememberMotionEnabled(): State<Float> {
    val context = LocalContext.current
    return produceState(initialValue = if (ValueAnimator.getDurationScale() > 0f) 1f else 0f) {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                val scale = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
                value = if (scale > 0f) 1f else 0f
            }
        }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        observer.onChange(false)
        awaitDispose { resolver.unregisterContentObserver(observer) }
    }
}

/**
 * tween の生成。durationMillis は Duration の定数、easing は Ease の値だけを渡す。
 * scale は互換のために受け取るが時間には掛けない（システム倍率は Compose が適用する）。
 * scale が 0f のときだけ、遷移を即時（snap）にして「アニメーションを減らす」を確実に反映する。
 */
fun <T> motionTween(durationMillis: Int, easing: Easing, scale: Float = 1f): FiniteAnimationSpec<T> =
    if (scale <= 0f || !ValueAnimator.areAnimatorsEnabled()) snap() else tween(durationMillis, easing = easing)
