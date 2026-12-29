package app.rinmado.palette

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as CanvasSize
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import app.rinmado.palette.ui.theme.LocalClearWallpaper
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space
import app.rinmado.palette.ui.theme.WallpaperEdge
import app.rinmado.palette.ui.theme.WallpaperInk
import app.rinmado.palette.ui.theme.overWallpaper
import java.time.YearMonth
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The minute tick is supplied by the existing home clock. No seconds animation or extra timer. */
@Composable
internal fun AnalogPart(now: ZonedDateTime, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val wallpaper = LocalClearWallpaper.current
    val ink = if (wallpaper) WallpaperInk else colors.onSurface
    val accent = if (wallpaper) WallpaperInk else colors.primary
    val time = now.format(DateTimeFormatter.ofPattern("H:mm"))
    BoxWithConstraints(modifier.fillMaxSize().clearAndSetSemantics { contentDescription = "アナログ時計 $time" },
        contentAlignment = Alignment.Center) {
        val diameter = minOf(maxWidth, maxHeight)
        Canvas(Modifier.size(diameter)) {
            val r = size.minDimension / 2f
            val outline = Size.outline.toPx()
            fun point(angle: Double, length: Float): Offset {
                val radians = angle * PI / 180 - PI / 2
                return center + Offset((cos(radians) * length).toFloat(), (sin(radians) * length).toFloat())
            }
            for (i in 0 until 12) {
                val a = i * 30.0
                val start = point(a, r * if (i % 3 == 0) .74f else .82f)
                val end = point(a, r * .91f)
                val stroke = maxOf(outline, r * if (i % 3 == 0) .045f else .025f)
                if (wallpaper) drawLine(WallpaperEdge, start, end, stroke + outline, StrokeCap.Round)
                drawLine(ink, start, end, stroke, StrokeCap.Round)
            }
            val hour = (now.hour % 12 + now.minute / 60.0) * 30.0
            val minute = now.minute * 6.0
            val hourEnd = point(hour, r * .48f)
            val minuteEnd = point(minute, r * .70f)
            val hand = maxOf(outline * 2, r * .055f)
            if (wallpaper) {
                drawLine(WallpaperEdge, center, hourEnd, hand * 1.4f + outline, StrokeCap.Round)
                drawLine(WallpaperEdge, center, minuteEnd, hand + outline, StrokeCap.Round)
            }
            drawLine(ink, center, hourEnd, hand * 1.4f, StrokeCap.Round)
            drawLine(accent, center, minuteEnd, hand, StrokeCap.Round)
            drawCircle(accent, hand * .78f, center)
        }
    }
}

internal fun monthCells(month: YearMonth): List<List<Int?>> {
    val offset = month.atDay(1).dayOfWeek.value % 7
    return List(6) { week ->
        List(7) { column -> (week * 7 + column + 1 - offset).takeIf { it in 1..month.lengthOfMonth() } }
    }
}

/** Compact tiles retain today's full date. Larger tiles show a month without per-day hit targets. */
@Composable
internal fun CalendarPart(now: ZonedDateTime, modifier: Modifier = Modifier) {
    val month = YearMonth.from(now)
    val label = now.format(DateTimeFormatter.ofPattern("yyyy年M月"))
    val today = now.format(DateTimeFormatter.ofPattern("M月d日 E", Locale.JAPAN))
    val colors = MaterialTheme.colorScheme
    val wallpaper = LocalClearWallpaper.current
    BoxWithConstraints(modifier.fillMaxSize().clearAndSetSemantics { contentDescription = "カレンダー $label 今日 $today" },
        contentAlignment = Alignment.Center) {
        val font = LocalDensity.current.fontScale.coerceAtLeast(1f)
        if (maxWidth < 168.dp * font || maxHeight < 200.dp * font) {
            BasicText(today, maxLines = 2,
                style = MaterialTheme.typography.titleMedium.copy(color = colors.onSurface,
                    textAlign = TextAlign.Center).overWallpaper(),
                autoSize = TextAutoSize.StepBased(minFontSize = MaterialTheme.typography.labelSmall.fontSize,
                    maxFontSize = MaterialTheme.typography.titleMedium.fontSize))
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                Text(label, style = MaterialTheme.typography.titleMedium.overWallpaper(), maxLines = 1)
                Row(Modifier.fillMaxWidth()) {
                    listOf("日", "月", "火", "水", "木", "金", "土").forEach { day ->
                        Text(day, Modifier.weight(1f), textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant).overWallpaper())
                    }
                }
                for (week in monthCells(month)) {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        week.forEach { day ->
                            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                if (day != null) {
                                    val selected = day == now.dayOfMonth
                                    val ring = if (wallpaper) WallpaperInk else colors.primary
                                    if (selected) Box(Modifier.matchParentSize().border(Size.outline, ring, CircleShape))
                                    Text(day.toString(), maxLines = 1,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            color = if (selected) ring else colors.onSurface).overWallpaper())
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun BatteryPart(percent: Int?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val wallpaper = LocalClearWallpaper.current
    val ink = if (wallpaper) WallpaperInk else colors.onSurface
    val amount = percent?.takeIf { it in 0..100 }
    val label = amount?.let { "$it%" } ?: "電池"
    Column(modifier.fillMaxSize().clearAndSetSemantics {
        contentDescription = amount?.let { "バッテリー残量 $it パーセント" } ?: "バッテリー残量を取得できません"
    }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        BasicText(label, maxLines = 1,
            style = MaterialTheme.typography.titleLarge.copy(color = ink, textAlign = TextAlign.Center).overWallpaper(),
            autoSize = TextAutoSize.StepBased(minFontSize = MaterialTheme.typography.labelSmall.fontSize,
                maxFontSize = MaterialTheme.typography.titleLarge.fontSize))
        Canvas(Modifier.widthIn(max = Size.clockDial).fillMaxWidth().height(Size.badge).padding(horizontal = Space.xs)) {
            val edge = Size.outline.toPx()
            val terminal = size.width * .06f
            val w = size.width - terminal - edge * 2
            val h = size.height - edge * 2
            val radius = CornerRadius(edge * 2)
            if (w <= edge * 2 || h <= edge * 2) return@Canvas
            val top = Offset(edge, edge)
            if (wallpaper) drawRoundRect(WallpaperEdge, top, CanvasSize(w, h), radius, style = Stroke(edge * 3))
            drawRoundRect(ink, top, CanvasSize(w, h), radius, style = Stroke(edge))
            drawRoundRect(ink, Offset(w + edge * 2, size.height * .35f),
                CanvasSize(terminal, size.height * .30f), radius)
            if (amount != null && amount > 0) {
                val fill = if (wallpaper) WallpaperInk else if (amount <= 15) colors.error else colors.primary
                drawRoundRect(fill, Offset(edge * 2, edge * 2),
                    CanvasSize((w - edge * 2) * amount / 100f, h - edge * 2), radius)
            }
        }
    }
}
