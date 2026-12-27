package app.rinmado.palette

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.core.view.descendants
import app.rinmado.palette.ui.theme.Appearance
import app.rinmado.palette.ui.theme.Palette
import app.rinmado.palette.ui.theme.RinmadoTheme
import java.util.concurrent.TimeUnit
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ja-rJP-w360dp-h800dp-port-mdpi")
class NavigationRegressionTest {
    private fun settle(ms: Long = 500) =
        shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    private fun withActivity(resume: Boolean = false, run: (PaletteActivity) -> Unit) {
        org.robolectric.RuntimeEnvironment.setQualifiers("ja-rJP-w360dp-h800dp-port-notnight-mdpi")
        val controller = Robolectric.buildActivity(PaletteActivity::class.java).create().start().visible()
        if (resume) controller.resume()
        try { run(controller.get()) } finally {
            if (resume) controller.pause()
            controller.stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun action(a: PaletteActivity, label: String): () -> Boolean {
        val root = (a.window.decorView as android.view.ViewGroup).descendants
            .filterIsInstance<RootForTest>().first().semanticsOwner.rootSemanticsNode
        fun find(n: SemanticsNode): SemanticsNode? {
            val config = n.config
            if (config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true ||
                config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true) return n
            return n.children.firstNotNullOfOrNull { find(it) }
        }
        val node = checkNotNull(find(root)) { label }
        return generateSequence(node) { it.parent }.firstNotNullOf { it.config.getOrNull(SemanticsActions.OnClick)?.action }
    }

    private val entry = DeviceIndex.Entry("fixture", "見本", "", DeviceIndex.Kind.FILE, Intent("sample.open"), null)
    private fun drawer(a: PaletteActivity) {
        a.page = Page.Apps
        a.setContent { RinmadoTheme(Appearance.Light, Palette.Paper) { Library(a, listOf(entry)) } }
        settle()
    }

    @Test fun toolbarBackClosesFilterBeforeLeavingLibrary() = withActivity { a ->
        drawer(a)
        action(a, "検索")()
        settle()
        action(a, "戻る")()
        settle()
        check(a.page == Page.Apps)
        action(a, "検索")()
        settle()
        action(a, "検索を閉じる")
        a.onBackPressedDispatcher.onBackPressed()
        settle()
        check(a.page == Page.Apps)
        action(a, "戻る")()
        check(a.page == Page.Home)
    }

    @Test fun duplicateLearningTapDoesNotLaunch() = withActivity(resume = true) { a ->
        a.learning = "みほん"
        drawer(a)
        val tap = action(a, "見本")
        tap()
        check(a.page == Page.Home && a.prefs.getString("alias:fixture", null) == "みほん")
        tap()
        check(shadowOf(a).nextStartedActivity == null)
    }

    @Test fun absentImeReturnsToAbcWithQueryIntact() = withActivity { a ->
        a.home.begin(TextFieldValue("ka", TextRange(1)))
        a.home.input(true)
        a.setContent {
            RinmadoTheme(Appearance.Light, Palette.Paper) { Field(a, a.home.state.collectAsState().value) }
        }
        settle(2500)
        val state = a.home.state.value
        check(!state.ime && state.value.text == "ka" && state.value.selection == TextRange(1))
    }

    @Test fun activeCompositionIsNotInterruptedByImeRecovery() = withActivity { a ->
        val value = TextFieldValue("か", composition = TextRange(0, 1))
        a.home.input(true)
        a.home.begin(value)
        a.setContent {
            RinmadoTheme(Appearance.Light, Palette.Paper) { Field(a, a.home.state.collectAsState().value) }
        }
        settle(2500)
        check(a.home.state.value.ime && a.home.state.value.value == value)
    }

    @Test fun backPreviewDoesNotRebindOrMeasureLiveWidgetGrid() = withActivity { a ->
        val board = a.widgets
        val placement = "grid3:4:76\nwidget:8:fixture/.Provider\t0\t0\t2\t1"
        a.prefs.edit().putString(BoardViewModel.CURRENT, placement).apply()
        board.model.reload()
        val original = board.data
        board.cell = 123
        a.setContent {
            RinmadoTheme(Appearance.Light, Palette.Paper) {
                HomeWidgets(HomePlacement(false), board, backPreview = true) {}
            }
        }
        settle()
        check(board.cell == 123 && board.data === original && board.host.views.isEmpty())
        check(a.prefs.getString(BoardViewModel.CURRENT, null) == placement)
    }

    @Test fun failedOwnershipWriteReleasesOnlyTheFreshAllocation() = withActivity { a ->
        val deleted = mutableListOf<Int>()
        val fake = object : AppWidgetHost(a, 1849) {
            override fun allocateAppWidgetId() = 71
            override fun deleteAppWidgetId(id: Int) { deleted += id }
        }
        val failing = object : SharedPreferences by a.prefs {
            override fun edit() = object : SharedPreferences.Editor by a.prefs.edit() {
                override fun putStringSet(key: String?, values: MutableSet<String>?) = this
                override fun commit() = false
            }
        }
        val board = object : WidgetHostBoard by a.widgets {
            override val prefs: SharedPreferences = failing
            override val editing = true
        }
        a.prefs.edit().putStringSet(HostedWidgets.OWNED, setOf("8")).apply()
        val host = HostedWidgets(board, fake)
        host.begin(AppWidgetProviderInfo().apply { provider = ComponentName("fixture", "fixture.Provider") })
        check(!host.waiting() && deleted == listOf(71))
        check(a.prefs.getStringSet(HostedWidgets.OWNED, null) == setOf("8"))
    }

    @Test fun invalidRestoreCannotRetireReferencedWidgetIds() = withActivity { a ->
        val host = a.widgets.host
        val prefs = a.prefs
        val placement = "grid3:4:76\nwidget:8:fixture/.Provider\t0\t0\t2\t1"
        prefs.edit().putStringSet(HostedWidgets.OWNED, setOf("8", "9"))
            .putString(BoardViewModel.PREVIOUS, placement).apply()
        val bundle = host.saveState().apply { putIntArray("draft", intArrayOf(8, 10)) }
        check(!host.restoreState(bundle) && !host.waiting())
        host.finishEdit(setOf(8, 10))
        check(prefs.getStringSet(HostedWidgets.OWNED, null) == setOf("8", "9"))
        check(prefs.getString(BoardViewModel.PREVIOUS, null) == placement)
    }

    @Test fun clearingCompositionDoesNotResubmitPreviousQuery() {
        val vm = HomeViewModel()
        vm.input(true)
        val generation = vm.begin(TextFieldValue("に", composition = TextRange(0, 1)))
        vm.enter { error("uncommitted") }
        vm.change(TextFieldValue())
        vm.input(false)
        vm.publish(generation, listOf(entry))
        check(!vm.state.value.editing && vm.state.value.hits.isEmpty())
        vm.enter { error("cleared") }
    }
}
