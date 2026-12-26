package app.rinmado.palette

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics

/** Keep the real destination inert until commit. Cancelling never discards an edit. */
@Composable
internal fun PredictivePage(
    enabled: Boolean,
    commit: () -> Unit,
    destination: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    var fraction by remember { mutableFloatStateOf(0f) }
    var direction by remember { mutableFloatStateOf(1f) }
    val currentCommit by rememberUpdatedState(commit)
    PredictiveBackHandler(enabled) { events ->
        try {
            events.collect { event ->
                direction = if (event.swipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                fraction = event.progress
            }
            currentCommit()
        } finally {
            fraction = 0f
        }
    }
    val motion = app.rinmado.palette.ui.theme.rememberMotionScale()
    val moving = enabled && fraction > 0f && motion > 0f
    val surface = MaterialTheme.colorScheme.surface
    Box(Modifier.fillMaxSize()) {
        if (moving) {
            Box(Modifier.matchParentSize().clearAndSetSemantics {}) { destination() }
            Box(Modifier.matchParentSize().pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
            })
        }
        Box(Modifier.fillMaxSize().graphicsLayer {
            val offset = if (moving) fraction * 0.1f else 0f
            translationX = size.width * offset * direction
            scaleX = 1f - offset
            scaleY = scaleX
            clip = moving
        }.then(if (moving) Modifier.background(surface) else Modifier)) { content() }
    }
}
