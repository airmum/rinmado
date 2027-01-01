package app.rinmado.palette

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.input.TextFieldValue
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
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import app.rinmado.palette.ui.theme.*
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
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

    @Test fun shortcutCoverMatchesHome() = shortcut(360, 800, false, false)
    @Test fun shortcutInsideMatchesHome() = shortcut(820, 760, false, true)
    @Test fun shortcutInsideLeftMatchesHome() = shortcut(820, 760, true, false)
    @Test fun shortcutLowScreenMatchesHome() = shortcut(780, 360, true, true, 2f)
    @Test fun shortcutUnpairedMatchesHome() = shortcut(820, 760, true, true, 1f, false)

    @Test fun enterStateReflectsTheCurrentQueryWithoutMovingTheKey() {
        RuntimeEnvironment.setQualifiers("ja-rJP-w360dp-h800dp-port-notnight-mdpi")
        val controller = Robolectric.buildActivity(PaletteActivity::class.java).create().start().visible()
        val a = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        var state by mutableStateOf(HomeState())
        try {
            a.prefs.edit().putString("sites", "0").apply()
            a.setContent {
                RinmadoTheme(Appearance.Light, Palette.Paper) {
                    Surface(Modifier.fillMaxSize()) {
                        HomeScreen(a, state, LayoutOptions(a), null, Modifier, 0, preview = true)
                    }
                }
            }
            fun enter(label: String, enabled: Boolean): Rect {
                main.idleFor(500, TimeUnit.MILLISECONDS)
                val root = (a.window.decorView as ViewGroup).descendants.filterIsInstance<RootForTest>()
                    .first().semanticsOwner.rootSemanticsNode
                fun find(n: SemanticsNode): SemanticsNode? =
                    if (n.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true) n
                    else n.children.firstNotNullOfOrNull { find(it) }
                val node = checkNotNull(find(root)) { "Missing Enter: $label" }
                check((node.config.getOrNull(SemanticsProperties.Disabled) == null) == enabled) { label }
                return node.boundsInRoot
            }
            val initial = enter("決定", false)
            val notice = NoticeListener.Item("demo", "app.sample", 1L, "配送", "お届け予定",
                "本日お届けします", "本日お届けします", "", true, true, true)
            a.notices.accept(listOf(notice), autoAdvance = false)
            a.info.tick()
            check(initial == enter("決定", false))
            val query = TextFieldValue("camera")
            state = HomeState(query, busy = true)
            check(initial == enter("決定、検索中", true))
            a.notices.accept(emptyList(), autoAdvance = false)
            a.info.tick()
            check(initial == enter("決定、検索中", true))
            state = HomeState(query, failure = "検索できませんでした")
            check(initial == enter("決定、候補を確認できません", false))
            state = HomeState(query, catalogWarning = "一部の検索先を読み込めませんでした")
            check(initial == enter("決定、候補を確認できません", false))
            state = HomeState(query, listOf(DeviceIndex.Entry("camera", "Camera", "", DeviceIndex.Kind.APP, null, null)))
            check(initial == enter("決定、選択した候補を開く", true))
            state = HomeState(query)
            check(initial == enter("決定、Googleで検索", true))
            state = HomeState()
            check(initial == enter("決定", false))
        } finally {
            controller.stop().destroy()
            main.idle()
        }
    }

    private fun shortcut(width: Int, height: Int, roomy: Boolean, left: Boolean, scale: Float = 1f, pair: Boolean = true) {
        val orientation = if (width > height) "land" else "port"
        RuntimeEnvironment.setQualifiers("ja-rJP-w${width}dp-h${height}dp-$orientation-notnight-mdpi")
        RuntimeEnvironment.setFontScale(scale)
        val controller = Robolectric.buildActivity(PaletteActivity::class.java).create().start().visible()
        val a = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        var layer by mutableStateOf(false)
        var state by mutableStateOf(HomeState())
        try {
            a.prefs.edit().putInt("home.abcSize.v2", if (roomy) 56 else 48)
                .putBoolean("pair", pair).putBoolean("boardLeft", left).putBoolean("shortcut.clear", true).apply()
            a.setContent {
                RinmadoTheme(Appearance.Light, Palette.Paper) {
                    Surface(Modifier.fillMaxSize()) {
                        if (layer) SearchLayer(a, state, emptyList(), 0, preview = true)
                        else HomeScreen(a, state, LayoutOptions(a), null, Modifier, 0, preview = true)
                    }
                }
            }
            fun anchors(): Map<String, Rect> {
                main.idleFor(500, TimeUnit.MILLISECONDS)
                val view = (a.window.decorView as ViewGroup).descendants.first { it is RootForTest } as RootForTest
                fun find(n: SemanticsNode, label: String): SemanticsNode? =
                    if (n.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true) n
                    else n.children.firstNotNullOfOrNull { find(it, label) }
                return listOf("q", "g", "m", "Fn", "削除", "端末キーボード").associateWith { label ->
                    checkNotNull(find(view.semanticsOwner.rootSemanticsNode, label)).boundsInRoot
                }
            }
            val expected = anchors()
            layer = true
            val idle = anchors()
            check(expected == idle) { "Home: $expected; shortcut: $idle" }
            state = HomeState(TextFieldValue("camera"))
            val typing = anchors()
            check(idle == typing) { "Shortcut idle: $idle; after input: $typing" }
            state = HomeState()
            check(idle == anchors())
        } finally {
            controller.stop().destroy()
            main.idle()
        }
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun hold(width: Int, height: Int, roomy: Boolean, scale: Float = 1f) {
        val orientation = if (width > height) "land" else "port"
        RuntimeEnvironment.setQualifiers("ja-rJP-w${width}dp-h${height}dp-$orientation-notnight-mdpi")
        RuntimeEnvironment.setFontScale(scale)
        val controller = Robolectric.buildActivity(PaletteActivity::class.java).create().start().visible()
        val a = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        fun advance(ms: Long) = main.idleFor(ms, TimeUnit.MILLISECONDS)
        val taps = mutableListOf<HapticFeedbackType>()
        val feedback = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                taps.add(hapticFeedbackType)
            }
        }
        try {
            a.prefs.edit().putInt("home.abcSize.v2", if (roomy) 56 else 48).putBoolean("home.clearKeys", true).apply()
            val clock = ZonedDateTime.of(2026, 12, 22, 7, 42, 0, 0, java.time.ZoneId.systemDefault())
            a.info.update("通常", null, clock)
            a.setContent {
                RinmadoTheme(Appearance.Light, Palette.Paper) {
                    Surface(Modifier.fillMaxSize()) {
                        val state by a.home.state.collectAsState()
                        CompositionLocalProvider(LocalHapticFeedback provides feedback) {
                            HomeScreen(a, state, LayoutOptions(a), null, Modifier, 0)
                        }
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
                check(taps.size == index + 1) { "Feedback must occur before release: $taps" }
                checkAnchor()
                if (index == 0 && scale == 1f) {
                    captureScreenRoboImage(previewFile("screens/$width-notnight-1.0/KeyHold.png"))
                }
                send(MotionEvent.ACTION_UP)
                advance(16)
                checkAnchor()
                advance(40)
                checkAnchor()
                check(taps.size == index + 1) { "Duplicate feedback: $taps" }
                check(a.home.state.value.value.text == sequence.take(index + 1))
            }
            advance(180)
            a.home.reset()
            advance(250)
            check(!a.home.state.value.editing)
            check(sequence.all { keyBounds(it.toString()) == anchors[it] })
            // A cancelled touch acknowledges the press without committing a character.
            // Turning off haptics still leaves the same key target and input.
            val point = anchors.getValue('g').center
            fun gesture(end: Int) {
                val start = SystemClock.uptimeMillis()
                for (action in listOf(MotionEvent.ACTION_DOWN, end)) {
                    val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, point.x, point.y, 0)
                    try { view.dispatchTouchEvent(event) } finally { event.recycle() }
                    advance(40)
                }
            }
            gesture(MotionEvent.ACTION_CANCEL)
            check(a.home.state.value.value.text.isEmpty())
            check(taps.size == sequence.length + 1)
            a.prefs.edit().putBoolean("keyHaptics", false).apply()
            a.home.keyboard(app.rinmado.palette.ui.components.AbcKeyboardMode.Symbols)
            advance(40)
            a.home.keyboard(app.rinmado.palette.ui.components.AbcKeyboardMode.Letters)
            advance(40)
            gesture(MotionEvent.ACTION_UP)
            check(a.home.state.value.value.text == "g")
            check(taps.size == sequence.length + 1)
        } finally {
            controller.stop().destroy()
            main.idle()
        }
    }
}
