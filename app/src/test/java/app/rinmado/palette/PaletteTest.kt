package app.rinmado.palette

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.rinmado.palette.ui.theme.*
import org.junit.Test

class PaletteTest {
    @Test fun savedIdsStayCompatible() {
        check(listOf(0, 1, 2, 4, 5).map { Palette.from(it) } ==
            listOf(Palette.Dynamic, Palette.Brand, Palette.Paper, Palette.Signal, Palette.Riso))
        check(Palette.from(3) == Palette.Paper)
        check(Palette.entries.none { it.pref == 3 })
        check(Palette.from(5) == Palette.Riso)
        check(Palette.entries.distinctBy { it.pref }.size == Palette.entries.size)
        check(Palette.from(-1) == Palette.Dynamic)
    }

    @Test fun themeTextContrast() {
        fun readable(ink: Color, paper: Color) {
            val a = ink.luminance()
            val b = paper.luminance()
            val ratio = (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
            check(ratio >= 4.5f) { "$ink on $paper = $ratio" }
        }
        // ResultRow uses primary on secondaryContainer for the selected row action.
        for (scheme in listOf(Paper, Ink, RisoLight, RisoDark)) with(scheme) {
            readable(primary, secondaryContainer)
        }
        readable(SignalOnRed, SignalRed)
        for (scheme in listOf(SignalLight, SignalDark, Paper, Ink, RisoLight, RisoDark, BrandLight, BrandDark)) with(scheme) {
            for (surfaceColor in listOf(surface, surfaceContainerLow, surfaceContainerHighest)) {
                readable(onSurface, surfaceColor)
                readable(primary, surfaceColor)
                readable(onSurfaceVariant, surfaceColor)
            }
            readable(onPrimary, primary)
            readable(onPrimaryContainer, primaryContainer)
            readable(onSecondaryContainer, secondaryContainer)
            readable(onTertiaryContainer, tertiaryContainer)
        }
    }
}
