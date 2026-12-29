/**
 * 時刻は呼び出し元から渡す（この部品自身は時計やタイマーを持たない）。
 * 判断: デジタルのみ描く。時計の更新に装飾アニメーションは加えない（§3-4）。
 * 判断: 日付と曜日は独立した表示状態とし、ローカライズ済み文字列を受け取る。
 * 判断: デジタルは安定版 TextAutoSize で headlineLarge まで縮小し、極端に狭い幅では省略する。
 */
package app.rinmado.palette.ui.components

import app.rinmado.palette.ui.theme.overWallpaper
import app.rinmado.palette.ui.theme.LocalClearWallpaper
import app.rinmado.palette.ui.theme.WallpaperEdge
import androidx.compose.ui.graphics.Shadow
import android.content.res.Configuration
import app.rinmado.palette.ui.theme.LocalHomeStyle
import app.rinmado.palette.ui.theme.ClockFace
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size as StampSize
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.rinmado.palette.ui.theme.TypeMetric

@Composable
fun ClockDisplay(state: ClockDisplayState, modifier: Modifier = Modifier, tile: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Column(modifier) {
        val typography = MaterialTheme.typography
        val style = (if (state.informationPane) typography.displayMedium else typography.displayLarge).copy(
            fontSize = if (tile) typography.displayMedium.fontSize else TypeMetric.clock,
            lineHeight = if (tile) typography.displayMedium.lineHeight else TypeMetric.clockLine,
            color = colors.onSurface,
            fontWeight = if (state.style == ClockStyle.Bold) FontWeight.Bold else FontWeight.Light,
            letterSpacing = TypeMetric.clockLetterSpacing,
            textAlign = if (tile) androidx.compose.ui.text.style.TextAlign.Center else typography.displayLarge.textAlign,
        ).overWallpaper()
        val celadon = !tile && LocalHomeStyle.current.clock == ClockFace.Lake
        val signal = !tile && LocalHomeStyle.current.clock == ClockFace.Dots &&
            state.timeText.length in 4..5 && state.timeText[state.timeText.length - 3] == ':' &&
            state.timeText.count { it.isDigit() } == state.timeText.length - 1
        if (!tile && LocalHomeStyle.current.clock == ClockFace.Print && ':' in state.timeText) {
            PrintClock(state.timeText, style.copy(
                fontWeight = if (state.style == ClockStyle.Bold) FontWeight.Black else FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ))
        } else if (signal) {
            SignalClock(state.timeText, state.style == ClockStyle.Bold)
        } else if (celadon) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                LakeMark()
                BasicText(state.timeText, Modifier.weight(1f), style = style.copy(
                    fontFeatureSettings = "tnum"),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = typography.headlineSmall.fontSize,
                        maxFontSize = style.fontSize))
            }
        } else BasicText(
            text = state.timeText,
            modifier = Modifier.fillMaxWidth(),
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(
                minFontSize = if (tile) typography.labelSmall.fontSize else typography.headlineLarge.fontSize,
                maxFontSize = style.fontSize,
            ),
        )
        if (state.showDate || state.showWeekday) {
            Text(listOfNotNull(state.dateText.takeIf { state.showDate }, state.weekdayText.takeIf { state.showWeekday })
                .joinToString(if (signal) "  /  " else "　"),
                modifier = if (signal) Modifier.padding(top = Space.s) else Modifier,
                style = (if (signal) typography.titleMedium.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                    else typography.titleMedium.copy(fontSize = TypeMetric.date))
                    .copy(color = if (celadon) colors.primary else colors.onSurface).overWallpaper())
        }
    }
}

// One text layout keeps the real time accessible. Only the colon gets a second ink layer.
@Composable
private fun PrintClock(time: String, style: TextStyle) {
    val colors = MaterialTheme.colorScheme
    val colon = time.indexOf(':')
    val bare = LocalClearWallpaper.current
    val bounds = remember(time) { mutableStateOf<Rect?>(null) }
    val digits = remember(time, style.color) {
        buildAnnotatedString {
            append(time)
            // A transparent glyph must not paint the clock's wallpaper shadow.
            addStyle(SpanStyle(color = style.color.copy(alpha = 0f), shadow = Shadow.None), colon, colon + 1)
        }
    }
    BasicText(
        text = digits,
        modifier = Modifier.fillMaxWidth().drawBehind {
            val box = bounds.value ?: return@drawBehind
            val side = minOf(box.width * .6f, box.height * .14f)
            val stamp = StampSize(side, side)
            for (sign in -1..1 step 2) {
                val at = Offset(box.center.x - side * .6f, box.center.y + sign * box.height * .14f - side * .4f)
                val registration = Offset(side * .22f, side * .19f)
                if (bare) {
                    val edge = Size.outline.toPx()
                    drawRect(WallpaperEdge, at - Offset(edge, edge),
                        StampSize(side + registration.x + edge * 2, side + registration.y + edge * 2))
                }
                drawRect(colors.tertiaryContainer, at + registration, stamp)
                drawRect(colors.primary, at, stamp)
            }
        },
        onTextLayout = { bounds.value = it.getBoundingBox(colon) },
        style = style, maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = MaterialTheme.typography.headlineSmall.fontSize,
            maxFontSize = style.fontSize),
    )
}

// The decorative landscape has no input or semantics of its own. It changes only with the theme.
@Composable
private fun LakeMark() {
    val colors = MaterialTheme.colorScheme
    val night = colors.surface.luminance() < 0.5f
    Canvas(Modifier.size(Size.lakeMark).clip(CircleShape)) {
        val u = size.minDimension
        drawRect(colors.primaryContainer)
        val sun = Offset(u * .63f, u * .35f)
        drawCircle(if (night) colors.tertiary else colors.tertiaryContainer, u * .18f, sun)
        if (night) drawCircle(colors.primaryContainer, u * .16f, Offset(u * .70f, u * .29f))
        drawCircle(colors.secondary, u * .62f, Offset(u * .05f, u * 1.01f))
        drawCircle(colors.primary, u * .67f, Offset(u * .94f, u * 1.18f))
        drawCircle(colors.onSurface, u * .88f, Offset(u * .28f, u * 1.62f))
    }
}

@Preview(name = "Clock Light 1", widthDp = 412, fontScale = 1f, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Clock Dark 1", widthDp = 412, fontScale = 1f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Clock Light 2", widthDp = 412, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Clock Dark 2", widthDp = 412, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun ClockDisplayPreview() = CatalogPreview {
    ClockDisplay(ClockDisplayState())
    ClockDisplay(ClockDisplayState(style = ClockStyle.Bold, informationPane = true))
    ClockDisplay(ClockDisplayState(showDate = true))
    ClockDisplay(ClockDisplayState(showWeekday = true))
}
