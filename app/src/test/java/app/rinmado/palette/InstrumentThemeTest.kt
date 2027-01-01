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
import app.rinmado.palette.ui.components.*
import app.rinmado.palette.ui.theme.*
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.util.concurrent.TimeUnit
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The new design gets its own images; existing theme baselines remain untouched. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class InstrumentThemeTest {
    @Test fun light() = render()
    @Test fun dark() = render(dark = true)
    @Test fun large() = render(scale = 2f)
    @Test fun largeDark() = render(dark = true, scale = 2f)
    @Test fun wallpaper() = render(wallpaper = true)
    @Test fun brightWallpaper() = render(wallpaper = true, brightFixture = true)
    @Test fun darkWallpaper() = render(wallpaper = true, brightFixture = false)
    @Test fun fnInside() = render(width = 780, mode = AbcKeyboardMode.Fn)
    @Test fun symbolsSplit() = render(width = 360, mode = AbcKeyboardMode.Symbols)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun render(dark: Boolean = false, scale: Float = 1f, wallpaper: Boolean = false,
                       brightFixture: Boolean? = null, width: Int = 360, mode: AbcKeyboardMode = AbcKeyboardMode.Letters) {
        RuntimeEnvironment.setQualifiers("ja-rJP-w${width}dp-h900dp-port-notnight-mdpi")
        RuntimeEnvironment.setFontScale(scale)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            controller.get().setContent {
                RinmadoTheme(if (dark) Appearance.Dark else Appearance.Light, Palette.Instrument) {
                    val colors = MaterialTheme.colorScheme
                    val fixture = brightFixture?.let { if (it) androidx.compose.ui.graphics.Color(0xFFF7F7F4)
                        else androidx.compose.ui.graphics.Color(0xFF101813) } ?: colors.inverseSurface
                    Column(Modifier.fillMaxSize().background(if (wallpaper) fixture else colors.surface)) {
                        CompositionLocalProvider(LocalClearWallpaper provides wallpaper,
                            app.rinmado.palette.ui.theme.LocalWallpaperContrast provides app.rinmado.palette.ui.theme.wallpaperContrast(fixture.luminance() > .5f)) {
                            ClockDisplay(ClockDisplayState(showDate = true, showWeekday = true),
                                Modifier.padding(16.dp))
                            // Idle, immediate pressed, toggle, shortcut and disabled states together.
                            Row(Modifier.fillMaxWidth().padding(top = 48.dp)) {
                                AbcKey(AbcKeyState("q"), {}, Modifier.weight(1f), clearKeys = wallpaper)
                                AbcKey(AbcKeyState("n", pressed = true), {}, Modifier.weight(1f), clearKeys = wallpaper)
                                AbcKey(AbcKeyState("⇧", toggled = true, functionKey = true), {}, Modifier.weight(1f), clearKeys = wallpaper)
                                AbcKey(AbcKeyState("w", fnVisible = true, assignmentLabel = "Wi-Fi"), {},
                                    Modifier.weight(1f), clearKeys = wallpaper, assignmentIcon = { CatalogIcon() })
                                AbcKey(AbcKeyState("p", enabled = false), {}, Modifier.weight(1f), clearKeys = wallpaper)
                            }
                            Spacer(Modifier.weight(1f))
                            AbcKeyboard(AbcKeyboardState(mode = mode, clearKeys = wallpaper,
                                assignments = listOf(FnAssignment("W", "Wi-Fi"), FnAssignment("C", "カメラ"))),
                                {}, {}, {}, {}, {}, {}, {}, {}, assignmentIcon = { CatalogIcon() })
                        }
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idleFor(800, TimeUnit.MILLISECONDS)
            captureScreenRoboImage(previewFile("instrument/$width-${if (dark) "dark" else "light"}-$scale-$wallpaper-$brightFixture-$mode.png"))
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
}
