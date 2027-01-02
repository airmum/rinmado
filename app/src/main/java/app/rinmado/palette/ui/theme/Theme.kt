package app.rinmado.palette.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle

// A light glyph and dark edge stay distinct on both light and dark parts of a photo.
internal data class WallpaperContrast(val ink: Color, val edge: Color)
internal fun wallpaperContrast(supportsDarkText: Boolean?): WallpaperContrast =
    if (supportsDarkText == true) WallpaperContrast(Color.Black, Color.White)
    else WallpaperContrast(Color.White, Color.Black)
internal val LocalWallpaperContrast = staticCompositionLocalOf { wallpaperContrast(null) }

// Scoped to content drawn directly over a photo, including borderless home widgets.
internal val LocalClearWallpaper = androidx.compose.runtime.compositionLocalOf { false }

@Composable
internal fun TextStyle.overWallpaper(): TextStyle =
    if (LocalClearWallpaper.current) copy(color = LocalWallpaperContrast.current.ink,
        shadow = Shadow(LocalWallpaperContrast.current.edge, blurRadius = with(LocalDensity.current) { Size.keyInset.toPx() }))
    else this

/** 設定「配色」の値。SharedPreferences キー "theme" の整数と 1:1（0 = 端末に合わせる, 1 = ライト, 2 = ダーク は旧版互換）。 */
enum class Appearance(val pref: Int) {
    System(0), Light(1), Dark(2);

    companion object {
        fun from(pref: Int): Appearance = entries.firstOrNull { it.pref == pref } ?: Dark
    }
}

/** 保存済みの「配色」は表示順と独立した pref で識別する。 */
enum class Palette(val pref: Int, val label: String) {
    Dynamic(0, "端末の色"), Brand(1, "Rinmado ブルー"), Paper(2, "生成り・墨黒"),
    Signal(4, "点と線"), Riso(5, "二色刷り"), Instrument(6, "計器");

    companion object {
        // The retired ID 3 belongs to no new palette. Preserve other saved IDs.
        fun from(pref: Int): Palette = if (pref == 3) Paper else entries.firstOrNull { it.pref == pref } ?: Dynamic
    }
}

// Palette IDs belong to saved settings. Components depend only on the appearance
// of their own part. Input, hit testing and search behaviour remain theme independent.
internal enum class KeyStyle { Ruled, Round, Print, Stamped, Tactile }
internal enum class ClockFace { Type, Dots, Print, Instrument }
internal enum class BandStyle { Flat, Pill }
internal enum class SelectionStyle { Edge, Pill }
internal enum class Marker { Bar, RedDot, Register }
internal enum class DecisionAccent { Primary, Signal }

internal data class HomeStyle(
    val keys: KeyStyle = KeyStyle.Tactile,
    val clock: ClockFace = ClockFace.Type,
    val band: BandStyle = BandStyle.Flat,
    val selection: SelectionStyle = SelectionStyle.Edge,
    val marker: Marker = Marker.Bar,
    val noticeBadge: Boolean = false,
    val decisionAccent: DecisionAccent = DecisionAccent.Primary,
)

private val plain = HomeStyle()
private val printStyle = HomeStyle(keys = KeyStyle.Print, clock = ClockFace.Print, marker = Marker.Register)
private val dots = HomeStyle(KeyStyle.Round, ClockFace.Dots, BandStyle.Pill, SelectionStyle.Pill, Marker.RedDot,
    noticeBadge = true, decisionAccent = DecisionAccent.Signal)
private val instrument = HomeStyle(keys = KeyStyle.Stamped, clock = ClockFace.Instrument)

internal val Palette.homeStyle: HomeStyle get() = when (this) {
    Palette.Dynamic, Palette.Paper, Palette.Brand -> plain
    Palette.Signal -> dots
    Palette.Riso -> printStyle
    Palette.Instrument -> instrument
}

internal val LocalHomeStyle = staticCompositionLocalOf { plain }

/** A confirmed action has the same visual meaning in a key, row and action control. */
internal data class DecisionColors(val container: Color, val content: Color)
internal fun ColorScheme.decisionColors(style: HomeStyle): DecisionColors = when (style.decisionAccent) {
    DecisionAccent.Primary -> DecisionColors(primary, onPrimary)
    DecisionAccent.Signal -> DecisionColors(SignalRed, SignalOnRed)
}

@Composable
internal fun decisionColors(): DecisionColors = MaterialTheme.colorScheme.decisionColors(LocalHomeStyle.current)

internal fun ColorScheme.swatch(style: HomeStyle): List<Color> {
    val accent = when (style.marker) {
        Marker.RedDot -> SignalRed
        Marker.Bar -> tertiary
        Marker.Register -> tertiaryContainer
    }
    return listOf(surfaceContainerLow, if (style.keys == KeyStyle.Round) onSurface else primary, accent)
}

/**
 * アプリ全体のテーマ。画面コードは MaterialTheme.colorScheme のロール名だけを使う（指示書 §6.1）。
 * minSdk 33 なのでダイナミックカラーは常に利用できる。
 */
@Composable
fun RinmadoTheme(
    appearance: Appearance = Appearance.System,
    palette: Palette = Palette.Dynamic,
    content: @Composable () -> Unit,
) {
    val dark = when (appearance) {
        Appearance.System -> isSystemInDarkTheme()
        Appearance.Light -> false
        Appearance.Dark -> true
    }
    val context = LocalContext.current
    val motion = LocalMotionEnabled.current ?: rememberMotionEnabled()
    CompositionLocalProvider(LocalHomeStyle provides palette.homeStyle, LocalMotionEnabled provides motion) {
        MaterialTheme(
            colorScheme = paletteScheme(context, palette, dark),
            typography = RinmadoTypography,
            shapes = RinmadoShapes,
            content = content,
        )
    }
}

internal fun paletteScheme(context: Context, palette: Palette, dark: Boolean): ColorScheme = when (palette) {
    Palette.Signal -> if (dark) SignalDark else SignalLight
    Palette.Paper -> if (dark) Ink else Paper
    Palette.Riso -> if (dark) RisoDark else RisoLight
    Palette.Instrument -> if (dark) InstrumentDark else InstrumentLight
    Palette.Dynamic -> dynamicScheme(context, dark)
    Palette.Brand -> if (dark) BrandDark else BrandLight
}

private fun dynamicScheme(context: Context, dark: Boolean): ColorScheme =
    if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

/** 指示書 §6.2: M3 の型スケールをそのまま使う。用途の割り当ては部品側で行う。 */
val RinmadoTypography: Typography = japaneseTypography()

/** 指示書 §6.4: M3 の既定 shape スケール（4 / 8 / 12 / 16 / 28 dp）と一致するため既定値を使う。 */
val RinmadoShapes: Shapes = Shapes()

// Material Theme Builder https://material-foundation.github.io/material-theme-builder/
// 2026-12-23 Source color → #174F95 → Apply。Color match はオフ、Standard Contrast。
// Export theme → Jetpack Compose (Theme.kt)。material-theme.zip の ui/theme/Theme.kt の
// lightScheme と darkScheme に同梱の Color.kt の値を展開。未指定の surfaceTint は M3 の既定に従う。
internal val BrandLight: ColorScheme = lightColorScheme(
    primary = Color(0xFF405F90),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6E3FF),
    onPrimaryContainer = Color(0xFF274777),
    secondary = Color(0xFF565F71),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDAE2F9),
    onSecondaryContainer = Color(0xFF3E4759),
    tertiary = Color(0xFF6F5575),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF9D8FD),
    onTertiaryContainer = Color(0xFF563E5C),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A),
    background = Color(0xFFF9F9FF),
    onBackground = Color(0xFF191C20),
    surface = Color(0xFFF9F9FF),
    onSurface = Color(0xFF191C20),
    surfaceVariant = Color(0xFFE0E2EC),
    onSurfaceVariant = Color(0xFF44474E),
    outline = Color(0xFF74777F),
    outlineVariant = Color(0xFFC4C6D0),
    scrim = Color(0xFF000000),
    inverseSurface = Color(0xFF2E3036),
    inverseOnSurface = Color(0xFFF0F0F7),
    inversePrimary = Color(0xFFAAC7FF),
    surfaceDim = Color(0xFFD9D9E0),
    surfaceBright = Color(0xFFF9F9FF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F3FA),
    surfaceContainer = Color(0xFFEDEDF4),
    surfaceContainerHigh = Color(0xFFE7E8EE),
    surfaceContainerHighest = Color(0xFFE2E2E9),
)

internal val BrandDark: ColorScheme = darkColorScheme(
    primary = Color(0xFFAAC7FF),
    onPrimary = Color(0xFF09305F),
    primaryContainer = Color(0xFF274777),
    onPrimaryContainer = Color(0xFFD6E3FF),
    secondary = Color(0xFFBEC7DC),
    onSecondary = Color(0xFF283141),
    secondaryContainer = Color(0xFF3E4759),
    onSecondaryContainer = Color(0xFFDAE2F9),
    tertiary = Color(0xFFDCBCE1),
    onTertiary = Color(0xFF3F2845),
    tertiaryContainer = Color(0xFF563E5C),
    onTertiaryContainer = Color(0xFFF9D8FD),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF111318),
    onBackground = Color(0xFFE2E2E9),
    surface = Color(0xFF111318),
    onSurface = Color(0xFFE2E2E9),
    surfaceVariant = Color(0xFF44474E),
    onSurfaceVariant = Color(0xFFC4C6D0),
    outline = Color(0xFF8E9099),
    outlineVariant = Color(0xFF44474E),
    scrim = Color(0xFF000000),
    inverseSurface = Color(0xFFE2E2E9),
    inverseOnSurface = Color(0xFF2E3036),
    inversePrimary = Color(0xFF405F90),
    surfaceDim = Color(0xFF111318),
    surfaceBright = Color(0xFF37393E),
    surfaceContainerLowest = Color(0xFF0C0E13),
    surfaceContainerLow = Color(0xFF191C20),
    surfaceContainer = Color(0xFF1D2024),
    surfaceContainerHigh = Color(0xFF282A2F),
    surfaceContainerHighest = Color(0xFF33353A),
)

// The accepted Fold mock uses cobalt for actions, vermilion for the agenda only.
internal val Paper = BrandLight.copy(
    primary = Color(0xFF1947E5), onPrimary = Color(0xFFFFFFFF), surfaceTint = Color(0xFF1947E5),
    primaryContainer = Color(0xFFE3EAFF), onPrimaryContainer = Color(0xFF12338F),
    secondaryContainer = Color(0xFFE3EAFF), onSecondaryContainer = Color(0xFF102350),
    tertiary = Color(0xFFB5341A), background = Color(0xFFFAF7EF), onBackground = Color(0xFF1B1B1A),
    surface = Color(0xFFFAF7EF), onSurface = Color(0xFF1B1B1A), surfaceBright = Color(0xFFFFFCF5),
    surfaceContainerLowest = Color(0xFFFFFDF7), surfaceContainerLow = Color(0xFFF5F2EA),
    surfaceContainer = Color(0xFFF1EEE6), surfaceContainerHigh = Color(0xFFEDE9E0),
    surfaceContainerHighest = Color(0xFFE5E1D8), onSurfaceVariant = Color(0xFF635F59),
    outlineVariant = Color(0xFFD6D1C7), outline = Color(0xFF78746D),
)
internal val Ink = BrandDark.copy(
    primary = Color(0xFFAFC5FF), onPrimary = Color(0xFF0A255D), surfaceTint = Color(0xFFAFC5FF),
    primaryContainer = Color(0xFF263761), onPrimaryContainer = Color(0xFFE3EAFF),
    secondaryContainer = Color(0xFF263761), onSecondaryContainer = Color(0xFFF4F6FF),
    tertiary = Color(0xFFFF7757), background = Color(0xFF151615), onBackground = Color(0xFFF5F2EB),
    surface = Color(0xFF151615), onSurface = Color(0xFFF5F2EB), surfaceDim = Color(0xFF151615),
    surfaceContainerLowest = Color(0xFF101110), surfaceContainerLow = Color(0xFF1E201F),
    surfaceContainer = Color(0xFF272827), surfaceContainerHigh = Color(0xFF303130),
    surfaceContainerHighest = Color(0xFF383937), onSurfaceVariant = Color(0xFFBEBDB6),
    outlineVariant = Color(0xFF434541), outline = Color(0xFF928F88),
)

// 点と線。赤は実行、選択位置、時刻の区切り。通常のテキストには無彩色を使う。
internal val SignalRed = Color(0xFFD82B1D)
internal val SignalDarkKey = Color(0xFF343537)
internal val SignalDarkFunction = Color(0xFF46474A)
internal val SignalOnRed = Color(0xFFFFFFFF)
internal val SignalLight = lightColorScheme(
    primary = Color(0xFFAC1B13), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDAD4), onPrimaryContainer = Color(0xFF73120D),
    secondary = Color(0xFF414244), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE3E3DF), onSecondaryContainer = Color(0xFF121315),
    tertiary = Color(0xFF191A1C), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD6D7D8), onTertiaryContainer = Color(0xFF171819),
    background = Color(0xFFF8F8F6), onBackground = Color(0xFF121315),
    surface = Color(0xFFF8F8F6), onSurface = Color(0xFF121315),
    surfaceVariant = Color(0xFFE3E3E1), onSurfaceVariant = Color(0xFF48494B),
    surfaceBright = Color(0xFFFFFFFF), surfaceDim = Color(0xFFD7D7D5),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFE5E5E3),
    surfaceContainer = Color(0xFFE1E1DF), surfaceContainerHigh = Color(0xFFDDDDDB),
    surfaceContainerHighest = Color(0xFFD7D7D4), surfaceTint = Color(0xFF494949),
    outline = Color(0xFF717174), outlineVariant = Color(0xFFB8B8B6),
    inverseSurface = Color(0xFF191A1C), inverseOnSurface = Color(0xFFF8F8F6),
    inversePrimary = Color(0xFFFF8179),
)
internal val SignalDark = darkColorScheme(
    primary = Color(0xFFFF8179), onPrimary = Color(0xFF350300),
    primaryContainer = Color(0xFF86170F), onPrimaryContainer = Color(0xFFFFE5E0),
    secondary = Color(0xFFC7C8CA), onSecondary = Color(0xFF121315),
    secondaryContainer = Color(0xFF303134), onSecondaryContainer = Color(0xFFF6F6F4),
    tertiary = Color(0xFFF6F6F3), onTertiary = Color(0xFF101113),
    tertiaryContainer = Color(0xFF37383A), onTertiaryContainer = Color(0xFFF6F6F4),
    background = Color(0xFF08090A), onBackground = Color(0xFFF5F5F2),
    surface = Color(0xFF08090A), onSurface = Color(0xFFF5F5F2),
    surfaceVariant = Color(0xFF343537), onSurfaceVariant = Color(0xFFC2C2BE),
    surfaceBright = Color(0xFF3A3B3D), surfaceDim = Color(0xFF08090A),
    surfaceContainerLowest = Color(0xFF000000), surfaceContainerLow = Color(0xFF121315),
    surfaceContainer = Color(0xFF1B1C1E), surfaceContainerHigh = Color(0xFF252629),
    surfaceContainerHighest = Color(0xFF303134), surfaceTint = Color(0xFFC7C8CA),
    outline = Color(0xFF949598), outlineVariant = Color(0xFF404144),
    inverseSurface = Color(0xFFF6F6F3), inverseOnSurface = Color(0xFF17181A),
    inversePrimary = Color(0xFFAC1B13),
)

// 二色刷り。朱の版は装飾と面に限定し、文字・意味のある境界には墨または青を使う。
internal val RisoLight = lightColorScheme(
    primary = Color(0xFF0061D5), onPrimary = Color(0xFFFFFDF5), surfaceTint = Color(0xFF0061D5),
    primaryContainer = Color(0xFFD7E6FF), onPrimaryContainer = Color(0xFF102E59),
    secondary = Color(0xFF593780), onSecondary = Color(0xFFFFFDF5),
    secondaryContainer = Color(0xFFD7E6FF), onSecondaryContainer = Color(0xFF17212A),
    tertiary = Color(0xFFA21F40), onTertiary = Color(0xFFFFFDF5),
    tertiaryContainer = Color(0xFFFF4D6D), onTertiaryContainer = Color(0xFF17212A),
    background = Color(0xFFF6EED8), onBackground = Color(0xFF17212A),
    surface = Color(0xFFF6EED8), onSurface = Color(0xFF17212A),
    surfaceVariant = Color(0xFFECE3CC), onSurfaceVariant = Color(0xFF4D4A44),
    surfaceBright = Color(0xFFFFFBF0), surfaceDim = Color(0xFFE1D7BC),
    surfaceContainerLowest = Color(0xFFFFFDF5), surfaceContainerLow = Color(0xFFF6EED8),
    surfaceContainer = Color(0xFFF5EDD7), surfaceContainerHigh = Color(0xFFF3EBD5),
    surfaceContainerHighest = Color(0xFFF1E9D3),
    outline = Color(0xFF656257), outlineVariant = Color(0xFFB5AD97),
    inverseSurface = Color(0xFF17212A), inverseOnSurface = Color(0xFFF6EED8),
    inversePrimary = Color(0xFFA9C9FF),
)
internal val RisoDark = darkColorScheme(
    primary = Color(0xFFA9C9FF), onPrimary = Color(0xFF17212A), surfaceTint = Color(0xFFA9C9FF),
    primaryContainer = Color(0xFF263D5C), onPrimaryContainer = Color(0xFFD7E6FF),
    secondary = Color(0xFFD5B4FF), onSecondary = Color(0xFF2B163B),
    secondaryContainer = Color(0xFF263D5C), onSecondaryContainer = Color(0xFFF6EED8),
    tertiary = Color(0xFFFFA1AB), onTertiary = Color(0xFF491921),
    tertiaryContainer = Color(0xFFFF7B8F), onTertiaryContainer = Color(0xFF17212A),
    background = Color(0xFF17212A), onBackground = Color(0xFFF6EED8),
    surface = Color(0xFF17212A), onSurface = Color(0xFFF6EED8),
    surfaceVariant = Color(0xFF30404F), onSurfaceVariant = Color(0xFFCFD8DE),
    surfaceBright = Color(0xFF344653), surfaceDim = Color(0xFF101920),
    surfaceContainerLowest = Color(0xFF11191F), surfaceContainerLow = Color(0xFF17212A),
    surfaceContainer = Color(0xFF1D2A35), surfaceContainerHigh = Color(0xFF23303D),
    surfaceContainerHighest = Color(0xFF303F4D),
    outline = Color(0xFF9EADB8), outlineVariant = Color(0xFF566271),
    inverseSurface = Color(0xFFF6EED8), inverseOnSurface = Color(0xFF17212A),
    inversePrimary = Color(0xFF0061D5),
)

// 計器。文字は墨緑、主刻度と選択・確定の目印には同じアクセントを使う。
internal val InstrumentLight = lightColorScheme(
    primary = Color(0xFF365B27), onPrimary = Color(0xFFFFFFFF), surfaceTint = Color(0xFF365B27),
    primaryContainer = Color(0xFFDCE8CA), onPrimaryContainer = Color(0xFF1D3914),
    secondary = Color(0xFF4D6043), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDEE7D5), onSecondaryContainer = Color(0xFF243422),
    tertiary = Color(0xFF365B27), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE3E8CC), onTertiaryContainer = Color(0xFF283519),
    error = Color(0xFFBA1A1A), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF93000A),
    background = Color(0xFFEEF1E9), onBackground = Color(0xFF182119),
    surface = Color(0xFFEEF1E9), onSurface = Color(0xFF182119),
    surfaceVariant = Color(0xFFDBE2D6), onSurfaceVariant = Color(0xFF465548),
    surfaceBright = Color(0xFFF8FAF4), surfaceDim = Color(0xFFD2DACD),
    surfaceContainerLowest = Color(0xFFF8FAF4), surfaceContainerLow = Color(0xFFE6EBE0),
    surfaceContainer = Color(0xFFE2E8DC), surfaceContainerHigh = Color(0xFFDAE2D5),
    surfaceContainerHighest = Color(0xFFD2DACD),
    outline = Color(0xFF6D7A6B), outlineVariant = Color(0xFFBFCBB8),
    inverseSurface = Color(0xFF243129), inverseOnSurface = Color(0xFFE6EDE5),
    inversePrimary = Color(0xFFD0ED80),
)

internal val InstrumentDark = darkColorScheme(
    primary = Color(0xFFD0ED80), onPrimary = Color(0xFF243509), surfaceTint = Color(0xFFD0ED80),
    primaryContainer = Color(0xFF35491F), onPrimaryContainer = Color(0xFFE9F6C8),
    secondary = Color(0xFFBAC9AE), onSecondary = Color(0xFF273728),
    secondaryContainer = Color(0xFF2F4232), onSecondaryContainer = Color(0xFFDCE9D4),
    tertiary = Color(0xFFD0ED80), onTertiary = Color(0xFF243509),
    tertiaryContainer = Color(0xFF3E4E28), onTertiaryContainer = Color(0xFFE3E8CC),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF141C18), onBackground = Color(0xFFE6EDE5),
    surface = Color(0xFF141C18), onSurface = Color(0xFFE6EDE5),
    surfaceVariant = Color(0xFF3E5042), onSurfaceVariant = Color(0xFFBECBBF),
    surfaceBright = Color(0xFF38463C), surfaceDim = Color(0xFF101813),
    surfaceContainerLowest = Color(0xFF101813), surfaceContainerLow = Color(0xFF1C2720),
    surfaceContainer = Color(0xFF243129), surfaceContainerHigh = Color(0xFF29382E),
    surfaceContainerHighest = Color(0xFF334438),
    outline = Color(0xFF91A18D), outlineVariant = Color(0xFF46584A),
    inverseSurface = Color(0xFFE6EDE5), inverseOnSurface = Color(0xFF182119),
    inversePrimary = Color(0xFF365B27),
)
