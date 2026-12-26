package app.rinmado.palette.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak

private fun TextStyle.japanese() = copy(
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineBreak = LineBreak(LineBreak.Strategy.Simple, LineBreak.Strictness.Normal, LineBreak.WordBreak.Phrase),
)

internal fun japaneseTypography(): Typography = with(Typography()) {
    copy(
        displayLarge = displayLarge.japanese(),
        displayMedium = displayMedium.japanese(),
        displaySmall = displaySmall.japanese(),
        headlineLarge = headlineLarge.japanese(),
        headlineMedium = headlineMedium.japanese(),
        headlineSmall = headlineSmall.japanese(),
        titleLarge = titleLarge.japanese(),
        titleMedium = titleMedium.japanese(),
        titleSmall = titleSmall.japanese(),
        bodyLarge = bodyLarge.japanese(),
        bodyMedium = bodyMedium.japanese(),
        bodySmall = bodySmall.japanese(),
        labelLarge = labelLarge.japanese(),
        labelMedium = labelMedium.japanese().copy(fontFeatureSettings = "tnum"),
        labelSmall = labelSmall.japanese(),
    )
}
