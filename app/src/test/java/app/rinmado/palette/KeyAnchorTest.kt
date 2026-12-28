package app.rinmado.palette

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.RootForTest
import androidx.core.view.descendants
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import app.rinmado.palette.ui.theme.*
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Provisional logical sizes from the QA emulator. No live apps or notifications. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KeyAnchorTest {
    @Test fun lowScreen() = hold(780, 360, true)
    @Test fun lowScreenLargeText() = hold(780, 360, true, 2f)
    @Test fun inside() = hold(820, 760, false)
    @Test fun cover() = hold(360, 800, false)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun hold(width: Int, height: Int, roomy: Boolean, scale: Float = 1f) {
        val orientation = if (width > height) "land" else "port"
        RuntimeEnvironment.setQualifiers("ja-rJP-w${width}dp-h${height}dp-$orientation-notnight-mdpi")
        RuntimeEnvironment.setFontScale(scale)
        val controller = Robolectric.buildActivity(PaletteActivity::class.java).create().start().visible()
        val a = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        fun advance(ms: Long) = main.idleFor(ms, TimeUnit.MILLISECONDS)
        try {
            a.prefs.edit().putInt("home.abcSize.v2", if (roomy) 56 else 48).putBoolean("home.clearKeys", true).apply()
            val clock = ZonedDateTime.of(2026, 12, 22, 7, 42, 0, 0, java.time.ZoneId.systemDefault())
            a.info.update("通常", null, clock)
            a.setContent {
                RinmadoTheme(Appearance.Light, Palette.Paper) {
                    Surface(Modifier.fillMaxSize()) {
                        val state by a.home.state.collectAsState()
                        HomeScreen(a, state, LayoutOptions(a), null, Modifier, 0)
                    }
                }
            }
            advance(500)
            val view = (a.window.decorView as ViewGroup).descendants
                .first { it is RootForTest }
            fun keyBounds(letter: String): Rect {
                fun find(n: SemanticsNode): SemanticsNode? =
                    if (n.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(letter) == true) n
                    else n.children.firstNotNullOfOrNull { find(it) }
                return checkNotNull(find((view as RootForTest).semanticsOwner.rootSemanticsNode)).boundsInRoot
            }
            val sequence = "gqpzm"
            val anchors = sequence.associateWith { keyBounds(it.toString()) }
            for ((index, letter) in sequence.withIndex()) {
                val original = anchors.getValue(letter)
                val point = original.center
                val down = SystemClock.uptimeMillis()
                fun send(action: Int) {
                    val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, point.x, point.y, 0)
                    try { view.dispatchTouchEvent(event) } finally { event.recycle() }
                }
                fun checkAnchor() {
                    val bounds = keyBounds(letter.toString())
                    check(bounds == original) { "$letter moved from $original to $bounds" }
                }
                send(MotionEvent.ACTION_DOWN)
                advance(if (index == 0) 170 else 32)
                checkAnchor()
                if (index == 0 && scale == 1f) {
                    captureScreenRoboImage(File("src/test/screenshots/screens/$width-notnight-1.0/KeyHold.png"))
                }
                send(MotionEvent.ACTION_UP)
                advance(16)
                checkAnchor()
                advance(40)
                checkAnchor()
                check(a.home.state.value.value.text == sequence.take(index + 1))
            }
            advance(180)
            a.home.reset()
            advance(250)
            check(!a.home.state.value.editing)
            check(sequence.all { keyBounds(it.toString()) == anchors[it] })
        } finally {
            controller.stop().destroy()
            main.idle()
        }
    }
}
