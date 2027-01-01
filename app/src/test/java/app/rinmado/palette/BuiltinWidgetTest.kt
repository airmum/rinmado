package app.rinmado.palette

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.rinmado.palette.ui.theme.Appearance
import app.rinmado.palette.ui.theme.LocalClearWallpaper
import app.rinmado.palette.ui.theme.Palette
import app.rinmado.palette.ui.theme.RinmadoTheme
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.time.YearMonth
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class BuiltinWidgetTest {
    @Test fun leapMonthSundayStartAndNoInventedDays() {
        val cells = monthCells(YearMonth.of(2024, 2))
        assertEquals(6, cells.size)
        assertEquals(listOf(null, null, null, null, 1, 2, 3), cells.first())
        assertEquals((1..29).toList(), cells.flatten().filterNotNull())
        assertEquals((1..31).toList(), monthCells(YearMonth.of(2026, 12)).flatten().filterNotNull())
    }

    @Test fun light() = render(false)
    @Test fun wallpaper() = render(true)
    @Test fun largeText() = render(false, 2f)
    @Test fun largeTextWallpaper() = render(true, 2f)
    @Test fun signalLight() = render(false, palette = Palette.Signal)
    @Test fun signalDark() = render(false, palette = Palette.Signal, dark = true)

    @Test fun instrumentLight() = render(false, palette = Palette.Instrument)
    @Test fun instrumentDark() = render(false, palette = Palette.Instrument, dark = true)
    @Test fun instrumentLarge() = render(false, 2f, palette = Palette.Instrument)
    @Test fun instrumentWallpaper() = render(true, palette = Palette.Instrument)
    @Test fun instrumentLargeWallpaper() = render(true, 2f, palette = Palette.Instrument)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun render(wallpaper: Boolean, scale: Float = 1f, palette: Palette = Palette.Riso, dark: Boolean = false) {
        RuntimeEnvironment.setQualifiers("ja-rJP-w360dp-h800dp-port-notnight-mdpi")
        RuntimeEnvironment.setFontScale(scale)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val now = ZonedDateTime.parse("2026-12-22T07:42:00+09:00")
        try {
            controller.get().setContent {
                RinmadoTheme(if (dark) Appearance.Dark else Appearance.Light, palette) {
                    val colors = MaterialTheme.colorScheme
                    Column(Modifier.fillMaxSize().background(if (wallpaper) colors.inverseSurface else colors.surface)
                        .padding(8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        CompositionLocalProvider(LocalClearWallpaper provides wallpaper,
                            app.rinmado.palette.ui.theme.LocalWallpaperContrast provides app.rinmado.palette.ui.theme.wallpaperContrast(colors.inverseSurface.luminance() > .5f)) {
                            Row(Modifier.fillMaxWidth().height(148.dp)) {
                                AnalogPart(now, Modifier.weight(1f))
                                BatteryPart(72, Modifier.weight(1f))
                            }
                            CalendarPart(now, Modifier.fillMaxWidth().height(240.dp))
                            Row(Modifier.fillMaxWidth().height(76.dp)) {
                                CalendarPart(now, Modifier.weight(1f))
                                BatteryPart(null, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idleFor(800, TimeUnit.MILLISECONDS)
            val suffix = if (scale == 1f) "" else "-large"
            val name = if (palette == Palette.Instrument) "instrument-${if (dark) "dark" else "light"}${if (wallpaper) "-wallpaper" else ""}" else if (palette == Palette.Signal) "signal-${if (dark) "dark" else "light"}" else if (wallpaper) "wallpaper" else "light"
            captureScreenRoboImage(previewFile("builtin/$name$suffix.png"))
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
}
