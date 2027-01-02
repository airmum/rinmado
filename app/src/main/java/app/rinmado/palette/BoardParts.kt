package app.rinmado.palette

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import app.rinmado.palette.ui.theme.ClockFace
import app.rinmado.palette.ui.theme.LocalHomeStyle
import app.rinmado.palette.ui.theme.SignalRed
import app.rinmado.palette.ui.theme.SignalOnRed
import app.rinmado.palette.ui.theme.LocalClearWallpaper
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space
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
    val wallpaperContrast = app.rinmado.palette.ui.theme.LocalWallpaperContrast.current
    val wallpaperInk = wallpaperContrast.ink
    val wallpaperEdge = wallpaperContrast.edge

    val colors = MaterialTheme.colorScheme
    val wallpaper = LocalClearWallpaper.current
    val ink = if (wallpaper) wallpaperInk else colors.onSurface
    val dots = LocalHomeStyle.current.clock == ClockFace.Dots
    val print = LocalHomeStyle.current.clock == ClockFace.Print
    val instrument = LocalHomeStyle.current.clock == ClockFace.Instrument
    val cap = if (instrument) StrokeCap.Butt else StrokeCap.Round
    val accent = if (wallpaper) wallpaperInk else if (dots) SignalRed else colors.primary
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
            if (diameter >= Size.widgetMinimum) {
                val contour = if (wallpaper) wallpaperEdge else colors.outlineVariant
                if (instrument) {
                    // Rectangular bezel, using the existing dial footprint and minute updates.
                    val inset = r * .04f
                    drawRoundRect(if (wallpaper) wallpaperEdge else colors.outline,
                        Offset(inset, inset), CanvasSize(size.width - inset * 2, size.height - inset * 2),
                        CornerRadius(r * .18f), style = Stroke(if (wallpaper) outline * 3 else outline))
                    if (wallpaper) drawRoundRect(wallpaperInk,
                        Offset(inset, inset), CanvasSize(size.width - inset * 2, size.height - inset * 2),
                        CornerRadius(r * .18f), style = Stroke(outline))
                } else drawCircle(contour, r * .98f, center, style = Stroke(outline))
            }
            for (i in 0 until 12) {
                val a = i * 30.0
                val start = point(a, r * if (i % 3 == 0) .74f else .82f)
                val end = point(a, r * .91f)
                val stroke = maxOf(outline, r * if (i % 3 == 0) .046f else .021f)
                if (dots && i % 3 != 0) {
                    val radius = maxOf(outline, r * .024f)
                    val position = point(a, r * .865f)
                    if (wallpaper) drawCircle(wallpaperEdge, radius + outline, position)
                    drawCircle(ink, radius, position)
                } else {
                    if (wallpaper) drawLine(wallpaperEdge, start, end, stroke + outline, cap)
                    drawLine(if (instrument && i % 3 == 0) accent else ink, start, end, stroke, cap)
                }
            }
            val hour = (now.hour % 12 + now.minute / 60.0) * 30.0
            val minute = now.minute * 6.0
            val hourEnd = point(hour, r * .48f)
            val minuteEnd = point(minute, r * .70f)
            val hand = maxOf(outline * 2, r * .055f)
            if (wallpaper) {
                drawLine(wallpaperEdge, center, hourEnd, hand * 1.4f + outline, cap)
                drawLine(wallpaperEdge, center, minuteEnd, hand + outline, cap)
            }
            drawLine(if (instrument) accent else ink, center, hourEnd, hand * 1.4f, cap)
            drawLine(accent, center, minuteEnd, hand, cap)
            if (wallpaper) drawCircle(wallpaperEdge, hand * .88f + outline, center)
            drawCircle(ink, hand * .88f, center)
            if (print && !wallpaper) drawCircle(colors.tertiaryContainer, hand * .55f, center + Offset(outline, outline))
            if (instrument) drawRect(accent, center - Offset(hand * .55f, hand * .55f), CanvasSize(hand * 1.1f, hand * 1.1f))
            else drawCircle(accent, hand * .48f, center)
        }
    }
}

internal fun monthCells(month: YearMonth): List<List<Int?>> {
    val offset = month.atDay(1).dayOfWeek.value % 7
    return List(6) { week ->
        List(7) { column -> (week * 7 + column + 1 - offset).takeIf { it in 1..month.lengthOfMonth() } }
    }
}

/** A small date tile still shows a complete, readable date at larger font scales. */
@Composable
internal fun DatePart(now: ZonedDateTime, modifier: Modifier = Modifier, weekday: Boolean = false, calendar: Boolean = false) {
    val wallpaperContrast = app.rinmado.palette.ui.theme.LocalWallpaperContrast.current
    val wallpaperInk = wallpaperContrast.ink

    val colors = MaterialTheme.colorScheme
    val instrument = LocalHomeStyle.current.clock == ClockFace.Instrument
    val photo = LocalClearWallpaper.current
    val date = now.format(DateTimeFormatter.ofPattern(if (calendar) "M月d日 E" else if (weekday) "d日 E" else "M月d日", Locale.JAPAN))
    BoxWithConstraints(modifier.fillMaxSize().clearAndSetSemantics { contentDescription = date },
        contentAlignment = Alignment.Center) {
        val font = LocalDensity.current.fontScale.coerceAtLeast(1f)
        if (maxWidth >= 72.dp * font && maxHeight >= 64.dp * font) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(now.format(DateTimeFormatter.ofPattern(if (calendar) "M月 E" else if (weekday) "EEEE" else "M月", Locale.JAPAN)),
                    style = MaterialTheme.typography.labelMedium.copy(color = colors.onSurfaceVariant).overWallpaper(),
                    maxLines = 1)
                BasicText(now.dayOfMonth.toString(), maxLines = 1,
                    modifier = if (instrument) Modifier.border(Size.outline,
                        if (photo) wallpaperInk else colors.primary, MaterialTheme.shapes.extraSmall).padding(horizontal = Space.s)
                        else Modifier,
                    style = MaterialTheme.typography.headlineMedium.copy(color = colors.onSurface,
                        fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                        fontFeatureSettings = "tnum").overWallpaper(),
                    autoSize = TextAutoSize.StepBased(minFontSize = MaterialTheme.typography.titleSmall.fontSize,
                        maxFontSize = MaterialTheme.typography.headlineMedium.fontSize))
            }
        } else {
            BasicText(date, maxLines = 2,
                style = MaterialTheme.typography.titleMedium.copy(color = colors.onSurface,
                    textAlign = TextAlign.Center).overWallpaper(),
                autoSize = TextAutoSize.StepBased(minFontSize = MaterialTheme.typography.labelSmall.fontSize,
                    maxFontSize = MaterialTheme.typography.titleMedium.fontSize))
        }
    }
}

/** The mark belongs to the theme, and has a clear outline over wallpaper. */
@Composable
internal fun Modifier.calendarTodayMark(selected: Boolean): Modifier {
    val wallpaperContrast = app.rinmado.palette.ui.theme.LocalWallpaperContrast.current
    val wallpaperInk = wallpaperContrast.ink

    if (!selected) return this
    val colors = MaterialTheme.colorScheme
    val style = LocalHomeStyle.current.clock
    val shape = if (style == ClockFace.Print || style == ClockFace.Instrument) MaterialTheme.shapes.extraSmall else CircleShape
    return if (LocalClearWallpaper.current) border(Size.outline, wallpaperInk, shape)
    else if (style == ClockFace.Instrument) background(colors.primary, shape)
    else background(if (style == ClockFace.Dots) SignalRed else colors.primaryContainer, shape)
}

@Composable
internal fun calendarDayInk(selected: Boolean): androidx.compose.ui.graphics.Color {
    val colors = MaterialTheme.colorScheme
    if (!selected || LocalClearWallpaper.current) return colors.onSurface
    return when (LocalHomeStyle.current.clock) {
        ClockFace.Dots -> SignalOnRed
        ClockFace.Instrument -> colors.onPrimary
        else -> colors.onPrimaryContainer
    }
}

/** Compact tiles retain today's full date. Larger tiles show a month without per-day hit targets. */
@Composable
internal fun CalendarPart(now: ZonedDateTime, modifier: Modifier = Modifier) {
    val month = YearMonth.from(now)
    val label = now.format(DateTimeFormatter.ofPattern("yyyy年M月"))
    val today = now.format(DateTimeFormatter.ofPattern("M月d日 E", Locale.JAPAN))
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.fillMaxSize().clearAndSetSemantics { contentDescription = "カレンダー $label 今日 $today" },
        contentAlignment = Alignment.Center) {
        val font = LocalDensity.current.fontScale.coerceAtLeast(1f)
        if (maxWidth < Size.calendarMonthWidth * font || maxHeight < Size.calendarMonthHeight * font) {
            DatePart(now, calendar = true)
        } else {
            // A fixed six-week grid retains the day positions across months.
            val weeks = monthCells(month)
            Column(Modifier.fillMaxSize().padding(horizontal = Space.xxs),
                verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                Text(label, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium).overWallpaper(),
                    maxLines = 1)
                Row(Modifier.fillMaxWidth()) {
                    listOf("日", "月", "火", "水", "木", "金", "土").forEachIndexed { index, day ->
                        Text(day, Modifier.weight(1f), textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelSmall.copy(color = if (index == 0 || index == 6)
                                colors.tertiary else colors.onSurfaceVariant).overWallpaper())
                    }
                }
                for (week in weeks) {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        week.forEach { day ->
                            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                if (day != null) {
                                    val selected = day == now.dayOfMonth
                                    if (selected) Box(Modifier.size(Size.icon * font).calendarTodayMark(true))
                                    Text(day.toString(), maxLines = 1,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            color = calendarDayInk(selected),
                                            fontFeatureSettings = "tnum").overWallpaper())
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
    val wallpaperContrast = app.rinmado.palette.ui.theme.LocalWallpaperContrast.current
    val wallpaperInk = wallpaperContrast.ink
    val wallpaperEdge = wallpaperContrast.edge

    val colors = MaterialTheme.colorScheme
    val wallpaper = LocalClearWallpaper.current
    val ink = if (wallpaper) wallpaperInk else colors.onSurface
    val amount = percent?.takeIf { it in 0..100 }
    val label = amount?.let { "$it%" } ?: "—%"
    Column(modifier.fillMaxSize().clearAndSetSemantics {
        contentDescription = amount?.let { "バッテリー残量 $it パーセント" } ?: "バッテリー残量を取得できません"
    }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        BasicText(label, maxLines = 1,
            style = MaterialTheme.typography.titleLarge.copy(color = if (amount != null && amount <= 15 && !wallpaper)
                colors.error else ink, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum").overWallpaper(),
            autoSize = TextAutoSize.StepBased(minFontSize = MaterialTheme.typography.labelSmall.fontSize,
                maxFontSize = MaterialTheme.typography.titleLarge.fontSize))
        Canvas(Modifier.widthIn(max = Size.clockDial).fillMaxWidth().height(Size.badge).padding(horizontal = Space.xs)) {
            val edge = Size.outline.toPx()
            val terminal = size.width * .06f
            val w = size.width - terminal - edge * 2
            val h = size.height - edge * 2
            val radius = CornerRadius(h / 2f)
            if (w <= edge * 2 || h <= edge * 2) return@Canvas
            val top = Offset(edge, edge)
            if (wallpaper) drawRoundRect(wallpaperEdge, top, CanvasSize(w, h), radius, style = Stroke(edge * 3))
            if (!wallpaper) drawRoundRect(colors.surfaceContainerHighest, top, CanvasSize(w, h), radius)
            drawRoundRect(ink, top, CanvasSize(w, h), radius, style = Stroke(edge))
            drawRoundRect(ink, Offset(w + edge * 2, size.height * .35f),
                CanvasSize(terminal, size.height * .30f), radius)
            if (amount != null && amount > 0) {
                val fill = if (wallpaper) wallpaperInk else if (amount <= 15) colors.error else colors.primary
                drawRoundRect(fill, Offset(edge * 2, edge * 2),
                    CanvasSize((w - edge * 2) * amount / 100f, h - edge * 2), CornerRadius((h - edge * 2) / 2f))
            }
        }
    }
}
