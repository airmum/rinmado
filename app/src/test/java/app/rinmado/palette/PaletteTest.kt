package app.rinmado.palette

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.rinmado.palette.ui.theme.*
import org.junit.Test

class PaletteTest {
    @Test fun wallpaperContrastUsesOnlyKnownDarkTextHint() {
        check(wallpaperContrast(true) == WallpaperContrast(Color.Black, Color.White))
        check(wallpaperContrast(false) == WallpaperContrast(Color.White, Color.Black))
        check(wallpaperContrast(null) == wallpaperContrast(false))
    }

    @Test fun savedIdsStayCompatible() {
        check(listOf(0, 1, 2, 4, 5, 6).map { Palette.from(it) } ==
            listOf(Palette.Dynamic, Palette.Brand, Palette.Paper, Palette.Signal, Palette.Riso, Palette.Instrument))
        check(Palette.from(3) == Palette.Paper)
        check(Palette.entries.none { it.pref == 3 })
        check(Palette.from(5) == Palette.Riso)
        check(Palette.entries.distinctBy { it.pref }.size == Palette.entries.size)
        check(Palette.from(-1) == Palette.Dynamic)
    }

    @Test fun themesRetainIndependentFacesAndAdoptTheSharedTactileKey() {
        check(Palette.Instrument.homeStyle.keys == KeyStyle.Stamped)
        check(Palette.Instrument.homeStyle.clock == ClockFace.Instrument)
        check(Palette.Paper.homeStyle.keys == KeyStyle.Tactile)
        check(Palette.Brand.homeStyle.keys == KeyStyle.Tactile)
        check(Palette.Dynamic.homeStyle.keys == KeyStyle.Tactile)
        check(Palette.Signal.homeStyle.keys == KeyStyle.Round)
        check(Palette.Riso.homeStyle.keys == KeyStyle.Print)
    }

    @Test fun decisionColorIsIndependentOfTheKeyAndRowShape() {
        val paper = Palette.Paper.homeStyle
        val signal = Palette.Signal.homeStyle
        check(Paper.decisionColors(paper.copy(keys = KeyStyle.Round, selection = SelectionStyle.Pill)) ==
            DecisionColors(Paper.primary, Paper.onPrimary))
        check(SignalLight.decisionColors(signal.copy(keys = KeyStyle.Tactile, selection = SelectionStyle.Edge)) ==
            DecisionColors(SignalRed, SignalOnRed))
    }

    @Test fun instrumentMeaningfulBoundaries() {
        for (scheme in listOf(InstrumentLight, InstrumentDark)) with(scheme) {
            for (paper in listOf(surface, surfaceContainerLowest, surfaceContainerHigh)) {
                val ratio = (maxOf(outline.luminance(), paper.luminance()) + .05f) /
                    (minOf(outline.luminance(), paper.luminance()) + .05f)
                check(ratio >= 3f) { "Instrument key border contrast $ratio" }
            }
        }
    }

    @Test fun themeTextContrast() {
        fun readable(ink: Color, paper: Color) {
            val a = ink.luminance()
            val b = paper.luminance()
            val ratio = (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
            check(ratio >= 4.5f) { "$ink on $paper = $ratio" }
        }
        // ResultRow uses primary on secondaryContainer for the selected row action.
        for (scheme in listOf(Paper, Ink, RisoLight, RisoDark, InstrumentLight, InstrumentDark)) with(scheme) {
            readable(primary, secondaryContainer)
        }
        readable(SignalOnRed, SignalRed)
        for (scheme in listOf(SignalLight, SignalDark, Paper, Ink, RisoLight, RisoDark, BrandLight, BrandDark, InstrumentLight, InstrumentDark)) with(scheme) {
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
