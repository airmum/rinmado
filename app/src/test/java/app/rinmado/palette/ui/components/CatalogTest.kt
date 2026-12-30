package app.rinmado.palette.ui.components

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.isSystemInDarkTheme
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import app.rinmado.palette.previewFile
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Render the actual Preview functions, including the separate dialog and sheet windows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CatalogTest {
    @Test fun light() = render(false, 1f)
    @Test fun dark() = render(true, 1f)
    @Test fun lightLarge() = render(false, 2f)
    @Test fun darkLarge() = render(true, 2f)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun render(dark: Boolean, scale: Float) {
        val mode = if (dark) "night" else "notnight"
        // A 412dp component preview, not a measured Fold8 display.
        val folder = previewFile("$mode-${scale.toInt()}x")
        fun capture(name: String, content: @Composable () -> Unit) {
            val height = if (name == "NoticeCard" || name == "NoticeDetail") 1600 else 960
            RuntimeEnvironment.setQualifiers("ja-rJP-w412dp-h${height}dp-port-$mode-mdpi")
            RuntimeEnvironment.setFontScale(scale)
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            try {
                controller.get().setContent {
                    check(isSystemInDarkTheme() == dark && LocalDensity.current.fontScale == scale)
                    content()
                }
                shadowOf(Looper.getMainLooper()).idleFor(800, TimeUnit.MILLISECONDS)
                captureScreenRoboImage(File(folder, "$name.png"))
            } finally {
                controller.pause().stop().destroy()
                shadowOf(Looper.getMainLooper()).idle()
            }
        }
        capture("AbcKey") { AbcKeyPreview() }
        AbcKeyboardPreviewModes().values.forEach { mode ->
            capture("AbcKeyboard-$mode") { AbcKeyboardPreview(mode) }
        }
        capture("AppTile") { AppTilePreview() }
        capture("ClockDisplay") { ClockDisplayPreview() }
        capture("InlineMessage") { InlineMessagePreview() }
        capture("NoticeCard") { NoticeCardPreview() }
        capture("NoticeDetail") { NoticeDetailPreview() }
        capture("NoticeStrip") { NoticeStripPreview() }
        capture("ResultRow") { ResultRowPreview() }
        capture("SearchField") { SearchFieldPreview() }
        capture("SettingPreview") { SettingPreviewPreview() }
        capture("SettingRow") { SettingRowPreview() }
        capture("WidgetTile") { WidgetTilePreview() }
        ChoiceModePreviewProvider().values.forEach { mode ->
            capture("ChoiceDialog-$mode") { ChoiceDialogPreview(mode) }
        }
        SheetExpandedPreviewProvider().values.forEach { expanded ->
            capture("Sheet-expanded-$expanded") { RinmadoBottomSheetPreview(expanded) }
        }
    }
}
