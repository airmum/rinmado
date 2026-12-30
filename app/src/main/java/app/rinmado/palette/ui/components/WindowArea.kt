package app.rinmado.palette.ui.components

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import app.rinmado.palette.ui.theme.Size

/** The current window minus permanent obstacles. Showing the IME must not switch Fold layouts. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun windowArea(): DpSize {
    val window = LocalWindowInfo.current.containerSize
    val bars = WindowInsets.systemBars.union(WindowInsets.navigationBarsIgnoringVisibility)
        .union(WindowInsets.displayCutout)
    val direction = LocalLayoutDirection.current
    return with(LocalDensity.current) {
        DpSize(
            (window.width - bars.getLeft(this, direction) - bars.getRight(this, direction)).coerceAtLeast(1).toDp(),
            (window.height - bars.getTop(this) - bars.getBottom(this)).coerceAtLeast(1).toDp(),
        )
    }
}

/**
 * Keep the navigation region reserved when the taskbar transiently disappears
 * during a resize. The OS still owns its dimensions and side; IME and cutout
 * protection are included without hard-coded navigation heights.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun dockInsets(): WindowInsets =
    WindowInsets.safeDrawing.union(WindowInsets.navigationBarsIgnoringVisibility)

/** Geometry shared by the home and the search shortcut, after system insets. */
internal fun pairedHome(area: DpSize, pair: Boolean): Boolean =
    area.height >= Size.compactHeight && area.width >= Size.wide && pair

internal fun resultsBesideKeys(area: DpSize, availableWidth: Dp, ime: Boolean): Boolean =
    area.height < Size.compactHeight && !ime && availableWidth >= Size.wide

internal fun companionPaneWidth(availableWidth: Dp): Dp =
    minOf(availableWidth / 2, availableWidth - Size.inputPaneMinimum).coerceAtLeast(Size.zero)
