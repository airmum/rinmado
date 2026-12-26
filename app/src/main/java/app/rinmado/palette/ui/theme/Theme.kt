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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** 設定「配色」の値。SharedPreferences キー "theme" の整数と 1:1（0 = 端末に合わせる, 1 = ライト, 2 = ダーク は旧版互換）。 */
enum class Appearance(val pref: Int) {
    System(0), Light(1), Dark(2);

    companion object {
        fun from(pref: Int): Appearance = entries.firstOrNull { it.pref == pref } ?: Dark
    }
}

/** 設定「配色の元」。SharedPreferences キー "palette"（新規）。0 = 端末の色, 1 = Rinmado ブルー, 2 = 生成り・墨黒。 */
enum class Palette(val pref: Int) {
    Dynamic(0), Brand(1), Paper(2);

    companion object {
        fun from(pref: Int): Palette = entries.firstOrNull { it.pref == pref } ?: Dynamic
    }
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
    val scheme = when (palette) {
        Palette.Paper -> if (dark) Ink else Paper
        Palette.Dynamic -> dynamicScheme(context, dark)
        Palette.Brand -> if (dark) BrandDark else BrandLight
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = RinmadoTypography,
        shapes = RinmadoShapes,
        content = content,
    )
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
private val BrandLight: ColorScheme = lightColorScheme(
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

private val BrandDark: ColorScheme = darkColorScheme(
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
private val Paper = BrandLight.copy(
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
private val Ink = BrandDark.copy(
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
