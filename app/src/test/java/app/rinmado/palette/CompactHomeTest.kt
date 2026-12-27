package app.rinmado.palette

import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.core.view.descendants
import app.rinmado.palette.ui.theme.Appearance
import app.rinmado.palette.ui.theme.Palette
import app.rinmado.palette.ui.theme.RinmadoTheme
import java.util.concurrent.TimeUnit
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ja-rJP-w780dp-h360dp-land-night-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CompactHomeTest {
    @Test fun resultAndInputFitBesideAllFourKeyRowsAtDoubleTextSize() {
        val previous = RuntimeEnvironment.getApplication().resources.configuration.fontScale
        RuntimeEnvironment.setFontScale(2f)
        val controller = Robolectric.buildActivity(PaletteActivity::class.java).create().start().visible()
        val a = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        val settings = mutableStateOf(0)
        val hit = DeviceIndex.Entry("calendar", "カレンダー", "", DeviceIndex.Kind.APP, null, null)
        val search = HomeState(TextFieldValue("ka"), listOf(hit))
        try {
            a.setContent {
                RinmadoTheme(Appearance.Dark, Palette.Paper) {
                    // Reserve system bar space even in a test window with zero insets.
                    Box(Modifier.fillMaxSize().padding(vertical = 24.dp)) {
                        key(settings.value) {
                            HomeScreen(a, search, LayoutOptions(a), null, Modifier, settings.value)
                        }
                    }
                }
            }
            for ((i, left) in listOf(true, false).withIndex()) {
                a.prefs.edit().putBoolean("boardLeft", left).putInt("home.abcSize.v2", if (left) 48 else 56).apply()
                settings.value = i
                main.idleFor(750, TimeUnit.MILLISECONDS)
                val root = (a.window.decorView as android.view.ViewGroup).descendants
                    .filterIsInstance<RootForTest>().first().semanticsOwner.rootSemanticsNode
                fun find(node: SemanticsNode, label: String): SemanticsNode? {
                    if (node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true ||
                        node.config.getOrNull(SemanticsProperties.EditableText)?.text == label ||
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true) return node
                    return node.children.firstNotNullOfOrNull { find(it, label) }
                }
                fun visible(label: String): androidx.compose.ui.geometry.Rect {
                    val node = checkNotNull(find(root, label)) { "Missing $label" }
                    val bounds = node.boundsInRoot
                    check(bounds.height > 0 && bounds.height >= node.size.height - 1) { "Clipped $label at $bounds" }
                    check(bounds.top >= 24 && bounds.bottom <= 336) { "Outside usable display: $label at $bounds" }
                    return bounds
                }
                val result = visible("カレンダー")
                val field = visible("ka")
                check(if (left) result.right <= field.left else result.left >= field.right)
                val keys = listOf("q", "a", "z", "Fn").map { visible(it) }
                check(field.bottom <= keys.first().top)
                check(keys.zipWithNext().all { (first, second) -> first.bottom <= second.top })
                visible("決定、選択した候補を開く")
                visible("Web検索先を選ぶ")
                check(find(root, "アプリ一覧") == null)
            }
        } finally {
            controller.stop().destroy()
            main.idle()
            RuntimeEnvironment.setFontScale(previous)
        }
    }
}
