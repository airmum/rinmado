package app.rinmado.palette.ui.components

import app.rinmado.palette.ui.theme.LocalClearWallpaper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.SignalRed

// Seven rows per digit. The five low bits in each row describe the lit dots.
private val digits = arrayOf(
    intArrayOf(14,17,17,17,17,17,14),
    intArrayOf(4,12,20,4,4,4,31),
    intArrayOf(14,17,1,2,4,8,31),
    intArrayOf(30,1,1,14,1,1,30),
    intArrayOf(2,6,10,18,31,2,2),
    intArrayOf(31,16,16,30,1,1,30),
    intArrayOf(14,16,16,30,17,17,14),
    intArrayOf(31,1,2,2,4,4,4),
    intArrayOf(14,17,17,14,17,17,14),
    intArrayOf(14,17,17,15,1,1,14),
)

@Composable
internal fun SignalClock(time: String, bold: Boolean) {
    val wallpaperContrast = app.rinmado.palette.ui.theme.LocalWallpaperContrast.current
    val wallpaperInk = wallpaperContrast.ink
    val wallpaperEdge = wallpaperContrast.edge

    val bare = LocalClearWallpaper.current
    val ink = if (bare) wallpaperInk else MaterialTheme.colorScheme.onSurface
    val label = time.padStart(5, '0')
    val width = Size.signalClock * LocalDensity.current.fontScale.coerceIn(1f, 1.35f)
    // Limit the preferred width outside the canvas so a short preview can also
    // constrain its height. The last dot must fit even after pixel rounding.
    Box(Modifier.width(width).semantics { contentDescription = time }) {
        Canvas(Modifier.aspectRatio(25f / 7f)) {
            val step = minOf(size.width / 25f, size.height / 7f)
            val radius = step * if (bold) .49f else .395f
            var start = 0
            for (character in label) {
                if (character == ':') {
                    for (row in 2..4 step 2) {
                        val position = Offset((start + .5f) * step, (row + .5f) * step)
                        if (bare) drawCircle(wallpaperEdge, step * .49f + Size.outline.toPx(), position)
                        drawCircle(if (bare) ink else SignalRed, step * .49f, position)
                    }
                    start += 2
                } else {
                    val digit = digits[character.digitToInt()]
                    for (row in digit.indices) for (column in 0..4) {
                        if (digit[row] and (16 shr column) != 0) {
                            val center = Offset((start + column + .5f) * step, (row + .5f) * step)
                            if (bare) drawCircle(wallpaperEdge, radius + Size.outline.toPx(), center)
                            drawCircle(ink, radius, center)
                        }
                    }
                    start += 6
                }
            }
        }
    }
}
