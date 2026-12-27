package app.rinmado.palette.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.DpSize

/** The current window minus permanent obstacles. Showing the IME must not switch Fold layouts. */
@Composable
internal fun windowArea(): DpSize {
    val window = LocalWindowInfo.current.containerSize
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val direction = LocalLayoutDirection.current
    return with(LocalDensity.current) {
        DpSize(
            (window.width - bars.getLeft(this, direction) - bars.getRight(this, direction)).coerceAtLeast(1).toDp(),
            (window.height - bars.getTop(this) - bars.getBottom(this)).coerceAtLeast(1).toDp(),
        )
    }
}
