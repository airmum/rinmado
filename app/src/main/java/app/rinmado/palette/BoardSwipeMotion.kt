package app.rinmado.palette

import android.animation.ValueAnimator
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.DpSize
import app.rinmado.palette.ui.theme.dragSpring
import kotlin.math.abs

internal fun swipeDirection(delta: Offset): Int =
    if (abs(delta.y) > abs(delta.x)) { if (delta.y < 0) 0 else 1 }
    else if (delta.x < 0) 2 else 3

// The bounded visual offset avoids binding or drawing a second widget host.
// The existing gesture detector owns the decision to commit or cancel the page change.
internal fun boardDragOffset(delta: Offset, limit: Float): Offset =
    if (swipeDirection(delta) <= 1) Offset(0f, (delta.y / 3f).coerceIn(-limit, limit))
    else Offset((delta.x / 3f).coerceIn(-limit, limit), 0f)

@Composable
internal fun Modifier.followBoardDrag(target: Offset, geometry: DpSize, enabled: Boolean = true): Modifier {
    // Discard a residual spring on a window change or when the keyboard takes over.
    val visible = if (enabled && ValueAnimator.areAnimatorsEnabled()) target else Offset.Zero
    val offset = key(geometry, enabled) {
        val animated by animateOffsetAsState(visible,
            animationSpec = if (visible == Offset.Zero) dragSpring() else snap(),
            label = "ウィジェット画面のスワイプ")
        animated
    }
    return graphicsLayer {
        translationX = offset.x
        translationY = offset.y
    }
}
