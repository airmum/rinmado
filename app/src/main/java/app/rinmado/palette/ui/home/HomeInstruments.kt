package app.rinmado.palette

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import app.rinmado.palette.ui.components.ClockDisplay
import app.rinmado.palette.ui.components.ClockDisplayState
import app.rinmado.palette.ui.components.ClockStyle
import app.rinmado.palette.ui.theme.*
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal const val ANALOG_HOME_FACE = 4
internal const val HOME_CALENDAR = "home.calendar"
private const val HIDDEN_FACE = 3

/** Share the same clock and calendar drawing between the setting preview and the home. */
@Composable
internal fun HomeInstruments(
    now: ZonedDateTime, face: Int, calendar: Boolean,
    modifier: Modifier = Modifier,
    clockModifier: Modifier = Modifier,
    calendarModifier: Modifier = Modifier,
) {
    if (face == HIDDEN_FACE && !calendar) return
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val font = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val height = minOf(maxHeight, if (calendar) Size.widgetPreviewTall * font else Size.clockDial)
        if (height < Size.touch) return@BoxWithConstraints
        val showClock = face != HIDDEN_FACE
        Row(Modifier.fillMaxWidth().height(height), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            if (showClock) {
                Box(Modifier.weight(1f).fillMaxHeight().then(clockModifier), contentAlignment = Alignment.Center) {
                    if (face == ANALOG_HOME_FACE) AnalogPart(now, Modifier.size(Size.clockDial))
                    else ClockDisplay(ClockDisplayState(
                        timeText = now.format(DateTimeFormatter.ofPattern("H:mm")),
                        style = if (face == 1) ClockStyle.Bold else ClockStyle.Light), tile = true)
                }
            }
            if (calendar) {
                HomeCalendar(now, Modifier.weight(if (showClock) 1.6f else 1f).fillMaxHeight().then(calendarModifier))
            }
        }
    }
}

/** The nearest seven days are useful even when a full month cannot fit. */
@Composable
private fun HomeCalendar(now: ZonedDateTime, modifier: Modifier) {
    val font = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val date = now.format(DateTimeFormatter.ofPattern("M月d日 E", Locale.JAPAN))
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        when {
            maxWidth >= Size.calendarMonthWidth * font && maxHeight >= Size.calendarMonthHeight * font -> CalendarPart(now)
            maxWidth >= Size.calendarWeekWidth * font && maxHeight >= Size.calendarWeekHeight * font -> {
                val start = now.minusDays((now.dayOfWeek.value % 7).toLong())
                val days = List(7) { start.plusDays(it.toLong()) }
                Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "カレンダー 今日 $date" },
                    verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    Text(date, style = MaterialTheme.typography.titleMedium.overWallpaper(), maxLines = 1)
                    Row(Modifier.fillMaxWidth()) {
                        days.forEach { day ->
                            val today = day.toLocalDate() == now.toLocalDate()
                            Column(Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                                Text(day.format(DateTimeFormatter.ofPattern("E", Locale.JAPAN)),
                                    style = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant).overWallpaper(),
                                    maxLines = 1)
                                Box(Modifier.fillMaxWidth().height(Size.icon * font)
                                    .calendarTodayMark(today),
                                    contentAlignment = Alignment.Center) {
                                    Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.labelMedium.copy(
                                        color = calendarDayInk(today),
                                        fontWeight = if (today) FontWeight.Bold else FontWeight.Normal).overWallpaper(),
                                        maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
            else -> DatePart(now, calendar = true)
        }
    }
}
