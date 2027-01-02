package app.rinmado.palette

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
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

    private fun action(a: PaletteActivity, label: String, decor: android.view.View = a.window.decorView,
                       longClick: Boolean = false): () -> Boolean {
        val root = (decor as android.view.ViewGroup).descendants
            .filterIsInstance<RootForTest>().first().semanticsOwner.rootSemanticsNode
        fun find(n: SemanticsNode): SemanticsNode? {
            val config = n.config
            if (config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true ||
                config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true) return n
            return n.children.firstNotNullOfOrNull { find(it) }
        }
        val node = checkNotNull(find(root)) { label }
        return generateSequence(node) { it.parent }.firstNotNullOf {
            if (longClick) it.config.getOrNull(SemanticsActions.OnLongClick)?.action
            else it.config.getOrNull(SemanticsActions.OnClick)?.action
        }
    }

    private val entry = DeviceIndex.Entry("fixture", "見本", "", DeviceIndex.Kind.FILE, Intent("sample.open"), null)
    private fun drawer(a: PaletteActivity) {
        a.page = Page.Apps
        a.setContent { RinmadoTheme(Appearance.Light, Palette.Paper) { Library(a, listOf(entry)) } }
        settle()
    }

    @Test fun nestedThemesShareMotionState() = withActivity { a ->
        var outer: androidx.compose.runtime.State<Float>? = null
        var inner: androidx.compose.runtime.State<Float>? = null
        a.setContent {
            RinmadoTheme(Appearance.Light, Palette.Paper) {
                outer = app.rinmado.palette.ui.theme.LocalMotionEnabled.current
                RinmadoTheme(Appearance.Dark, Palette.Instrument) {
                    inner = app.rinmado.palette.ui.theme.LocalMotionEnabled.current
                }
            }
        }
        settle()
        check(outer != null && outer === inner)
    }

    @Test fun settingsSearchNormalizesAndCombinesTerms() = withActivity { a ->
        val settings = SettingsState(a, emptyList(), "ＡＢＣ キー", emptyMap<String, Any>())
        check(settings.matches("abc", "キーボード"))
        check(!settings.matches("abc", "通知"))
        check(SettingsState(a, emptyList(), "", emptyMap<String, Any>()).matches("通知"))
    }

    @Test fun drawerIndexMovesWithinTheSamePage() = withActivity { a ->
        val rows = listOf("Alpha", "Beta").map { name ->
            DeviceIndex.Entry(name, name, "", DeviceIndex.Kind.FILE, Intent("sample.open"), null)
        }
        a.page = Page.Apps
        a.setContent { RinmadoTheme(Appearance.Light, Palette.Paper) { Library(a, rows) } }
        settle()
        action(a, "B へ移動")()
        settle()
        check(a.page == Page.Apps && a.overlay == null)
    }

    @Test fun homeSettingsHasDirectNavigationAndRetainsOtherActionsOnHold() = withActivity { a ->
        a.setContent { RinmadoTheme(Appearance.Light, Palette.Paper) { HomeSettingsButton(a) } }
        settle()
        action(a, "設定")()
        check(a.page == Page.Settings && a.overlay == null)
        a.go(Page.Home)
        settle()
        action(a, "設定", longClick = true)()
        check(a.page == Page.Home && a.overlay == Overlay.More)
    }

    @Test fun widgetPickerRequestIsScopedToTheBoardEntry() = withActivity { a ->
        a.addWidgetFromHome()
        check(a.page == Page.Board && a.boardAddOnEntry)
        a.closeBoard()
        check(a.page == Page.Home && !a.boardAddOnEntry)
        a.settings("widgets")
        a.go(Page.Board)
        check(a.boardReturnToSettings && !a.boardAddOnEntry)
        a.closeBoard()
        check(a.page == Page.Settings)
    }

    @Test fun collapsedNoticeCanOpenTheOriginalWithoutExpanding() = withActivity { a ->
        val notice = app.rinmado.palette.ui.components.NoticeData("id", "見本", "12:00",
            "通知タイトル", "概要", "本文")
        var open = 0
        var expanded = false
        a.setContent {
            RinmadoTheme(Appearance.Light, Palette.Paper) {
                app.rinmado.palette.ui.components.NoticeCard(notice,
                    app.rinmado.palette.ui.components.NoticeCardState(),
                    { expanded = it(app.rinmado.palette.ui.components.NoticeCardState()).expanded },
                    onOpen = { open++ }, onDismiss = {}, icon = {})
            }
        }
        settle()
        action(a, "元アプリで開く")()
        check(open == 1 && !expanded)
    }

    @Test fun directWidgetAdjustmentCanBeCancelledAndCommittedWithoutOpeningTheBoard() = withActivity(resume = true) { a ->
        val placement = HomePlacement(false)
        a.setContent { RinmadoTheme(Appearance.Light, Palette.Paper) { HomeWidgets(placement, a.widgets) {} } }
        settle()
        val original = checkNotNull(a.widgets.data)
        val tile = original.items[1]
        placement.select(1, tile)
        settle()
        fun openAdjustment(): android.view.View {
            val root = (a.window.decorView as android.view.ViewGroup).descendants.filterIsInstance<RootForTest>()
                .first().semanticsOwner.rootSemanticsNode
            fun find(n: SemanticsNode): androidx.compose.ui.semantics.CustomAccessibilityAction? {
                val match = n.config.getOrNull(SemanticsActions.CustomActions)?.firstOrNull {
                    it.label == "位置とサイズを調整"
                }
                return match ?: n.children.firstNotNullOfOrNull(::find)
            }
            check(checkNotNull(find(root)).action())
            settle()
            return checkNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog().window).decorView
        }
        val first = openAdjustment()
        action(a, "右へ", first)()
        action(a, "取消", first)()
        settle()
        check(a.widgets.data === original)
        val second = openAdjustment()
        action(a, "右へ", second)()
        settle()
        action(a, "適用", second)()
        settle()
        check(a.page == Page.Home)
        check(a.widgets.data?.items?.get(1) == tile.at(tile.x() + 1, tile.y(), tile.w(), tile.h()))
        check(a.widgets.data?.widgetIds() == original.widgetIds())
        check(placement.isSelected(1, a.widgets.data?.items?.get(1)))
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

    @Test fun composedWebResultsPresentOnlyTheCurrentFirstProvider() = withActivity { a ->
        a.prefs.edit().putString("sites", "6,0").apply()
        a.home.publish(a.home.begin(TextFieldValue("sample")), emptyList())
        a.overlay = Overlay.Web
        a.setContent {
            RinmadoTheme(Appearance.Light, Palette.Paper) {
                Results(a, a.home.state.collectAsState().value, true)
            }
        }
        settle()
        check(a.home.webProviderShown(a.home.state.value) == null)
        a.overlay = null
        repeat(20) {
            if (a.home.webProviderShown(a.home.state.value) == null) {
                Thread.sleep(10)
                settle(50)
            }
        }
        check(a.home.webProviderShown(a.home.state.value) == 6)
        action(a, "DuckDuckGo で検索")
        a.home.begin(TextFieldValue("changed"))
        check(a.home.webProviderShown(a.home.state.value) == null)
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

    @Test fun directAppLaunchDoesNotLearnActiveSearchText() = withActivity(resume = true) { a ->
        val target = DeviceIndex.Entry("app:sample/.Main", "Sample", "", DeviceIndex.Kind.APP,
            Intent(), ComponentName("sample", "sample.Main"))
        a.prefs.edit().putBoolean("rememberLaunches", true).apply()
        a.home.begin(TextFieldValue("sample"))
        a.open(target)
        Personalization.awaitQueuedWrites()
        val events = a.model.habits.localHistory(System.currentTimeMillis()).filter { it.packageName() == "sample" }
        check(events.size == 1 && events.single().shortQuery().isEmpty()) { events.toString() }
    }

    @Test fun selectedSearchResultLearnsOnlyBoundedPrefix() = withActivity(resume = true) { a ->
        val target = DeviceIndex.Entry("app:sample/.Main", "Sample", "", DeviceIndex.Kind.APP,
            Intent(), ComponentName("sample", "sample.Main"))
        a.prefs.edit().putBoolean("rememberLaunches", true).apply()
        a.home.publish(a.home.begin(TextFieldValue("sample")), listOf(target))
        a.setContent {
            RinmadoTheme(Appearance.Light, Palette.Paper) {
                Results(a, a.home.state.collectAsState().value, false)
            }
        }
        settle()
        action(a, "Sample")()
        Personalization.awaitQueuedWrites()
        val events = a.model.habits.localHistory(System.currentTimeMillis()).filter { it.packageName() == "sample" }
        check(events.size == 1 && events.single().shortQuery() == "samp" && events.single().prefixOnly()) { events.toString() }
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

    @Test fun narrowSearchOffersLibraryInTheMoreMenu() = withActivity { a ->
        a.home.begin(TextFieldValue("sample"))
        a.setContent {
            RinmadoTheme(Appearance.Light, Palette.Paper) {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(1f, 2f)) {
                    Field(a, a.home.state.collectAsState().value)
                    if (a.overlay == Overlay.More) Options(a)
                }
            }
        }
        settle()
        action(a, "その他、アプリ一覧")()
        settle()
        check(a.moreIncludesLibrary)
        check(a.overlay == Overlay.More)
        val dialog = checkNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog())
        action(a, "アプリ一覧", checkNotNull(dialog.window).decorView)()
        check(a.page == Page.Apps)
    }

    @Test fun settingsSearchWithNoMatchesShowsEmptyState() = withActivity { a ->
        a.page = Page.Settings
        a.settingsPosition = PaletteActivity.SettingsPosition("", "zzzz-unmatched-setting")
        a.setContent {
            RinmadoTheme(Appearance.Light, Palette.Paper) {
                SettingsScreen(a, emptyList(), "", {}, {})
            }
        }
        fun containsText(node: SemanticsNode): Boolean =
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "一致する設定はありません" } == true ||
                node.children.any(::containsText)
        fun visible(): Boolean {
            val root = (a.window.decorView as android.view.ViewGroup).descendants
                .filterIsInstance<RootForTest>().firstOrNull() ?: return false
            return containsText(root.semanticsOwner.rootSemanticsNode)
        }
        repeat(20) {
            if (!visible()) { Thread.sleep(10); settle(50) }
        }
        check(visible())
    }

    @Test fun searchTargetsAreDiscoverableTogetherAndKeepExistingPreferences() = withActivity { a ->
        a.page = Page.Settings
        a.prefs.edit().putBoolean("contacts", true).apply()
        a.settingsPosition = PaletteActivity.SettingsPosition("", "検索対象")
        a.setContent {
            RinmadoTheme(Appearance.Light, Palette.Paper) { SettingsScreen(a, emptyList(), "", {}, {}) }
        }
        settle()
        val root = (a.window.decorView as android.view.ViewGroup).descendants
            .filterIsInstance<RootForTest>().first().semanticsOwner.rootSemanticsNode
        fun has(node: SemanticsNode, label: String): Boolean =
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true ||
                node.children.any { has(it, label) }
        for (label in listOf("端末設定も検索する", "休止中のアプリも検索する", "アプリのショートカットも検索する",
            "連絡先", "カレンダーの予定", "フォルダ")) check(has(root, label)) { label }
        check(!a.prefs.getBoolean(SearchExpansion.SETTINGS, false))
        action(a, "端末設定も検索する")()
        settle()
        check(a.prefs.getBoolean(SearchExpansion.SETTINGS, false))
        check(a.prefs.getBoolean("contacts", false))
    }

    @Test fun builtinCatalogAddsOnlyTheChosenKindAndSupportedWidth() = withActivity { a ->
        var chosen: Pair<String, BuiltinSize>? = null
        a.setContent {
            RinmadoTheme(Appearance.Light, Palette.Paper) {
                BuiltinCatalog(3) { kind, size -> chosen = kind to size }
            }
        }
        settle()
        check(chosen == null)
        action(a, "アナログ時計")()
        check(chosen == ("analog" to BuiltinSize(2, 2)))
        check(builtinDefaultSize("calendar", 3) == BuiltinSize(3, 3))
    }

    @Test fun boardDragFeedbackFollowsOnlyDominantAxisAndIsBounded() {
        check(swipeDirection(androidx.compose.ui.geometry.Offset(-80f, 15f)) == 2)
        check(swipeDirection(androidx.compose.ui.geometry.Offset(10f, 90f)) == 1)
        check(boardDragOffset(androidx.compose.ui.geometry.Offset(-300f, 10f), 64f) ==
            androidx.compose.ui.geometry.Offset(-64f, 0f))
        check(boardDragOffset(androidx.compose.ui.geometry.Offset(6f, 90f), 64f) ==
            androidx.compose.ui.geometry.Offset(0f, 30f))
    }

    @Test fun widgetEditorReturnsToTheSettingsGroupThatOpenedIt() = withActivity(resume = true) { a ->
        a.settings()
        a.settingsPosition = PaletteActivity.SettingsPosition("widgets", "", 108)
        a.go(Page.Board)
        settle()
        check(a.boardReturnToSettings)
        a.back()
        settle()
        check(a.page == Page.Settings)
        check(a.settingsPosition?.page == "widgets" && a.settingsPosition?.scroll == 108)
        a.settings()
        check(a.settingsPosition == null)
    }

    @Test fun boardOpensWithoutEditorAndOnlyOppositeSwipeReturns() = withActivity(resume = true) { a ->
        val touch = (a.window.decorView as android.view.ViewGroup).descendants.first { it is RootForTest }
        fun gesture(dx: Float, dy: Float, hold: Boolean = false) {
            val down = SystemClock.uptimeMillis()
            fun send(action: Int, f: Float) {
                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 180f + dx * f, 540f + dy * f, 0)
                try { touch.dispatchTouchEvent(event) } finally { event.recycle() }
            }
            send(MotionEvent.ACTION_DOWN, 0f)
            settle(30)
            if (hold) {
                repeat(android.view.ViewConfiguration.getLongPressTimeout() / 16 + 15) {
                    settle(16)
                }
                check(a.widgets.editing) { "No editor during hold: ${a.page}, ${a.overlay}, ${a.boardFrom}, ${a.widgets.model.state.value.message}" }
            }
            send(MotionEvent.ACTION_MOVE, 0.4f)
            settle(40)
            send(MotionEvent.ACTION_MOVE, 1f)
            settle(40)
            send(MotionEvent.ACTION_UP, 1f)
            settle()
        }
        settle()
        for ((i, direction) in listOf(0f to 120f, 0f to -120f, 120f to 0f, -120f to 0f).withIndex()) {
            val (dx, dy) = direction
            a.prefs.edit().putInt("gesture.$i", 2).commit()
            a.gesture(i)
            settle()
            check(a.page == Page.Board && !a.widgets.editing)
            gesture(-dx, -dy)
            gesture(dx / 5, dy / 5)
            check(a.page == Page.Board)
            gesture(dx, dy)
            check(a.page == Page.Home) { "Return from $i" }
        }
        // A reverse swipe that starts away from the edge must only scroll, even if it reaches the edge.
        a.prefs.edit().putString(BoardViewModel.CURRENT, "grid3:3:76\nlight\t0\t11\t1\t1").commit()
        a.gesture(0)
        settle()
        gesture(0f, -360f)
        settle(800)
        gesture(0f, 360f)
        settle(800)
        check(a.page == Page.Board)
        gesture(0f, 180f)
        check(a.page == Page.Home)
        a.gesture(2)
        settle()
        gesture(0f, 0f, hold = true)
        check(a.widgets.editing) { "Long press did not open editor: ${a.page}, ${a.widgets.data?.encode()}" }
        gesture(120f, 0f)
        check(a.page == Page.Board && a.widgets.editing)
    }

    @Test fun homeAppearanceCanSelectTheAnalogClockAndCalendar() = withActivity { a ->
        a.page = Page.Settings
        a.settingsPosition = PaletteActivity.SettingsPosition("home", "ホームの時計")
        a.setContent {
            RinmadoTheme(Appearance.Light, Palette.Paper) { SettingsScreen(a, emptyList(), "home", {}, {}) }
        }
        settle()
        action(a, "ホームの時計")()
        settle()
        val dialog = checkNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog())
        action(a, "アナログ", checkNotNull(dialog.window).decorView)()
        settle()
        check(a.prefs.getInt("face", 0) == 0)
        action(a, "適用", checkNotNull(dialog.window).decorView)()
        settle()
        check(a.prefs.getInt("face", -1) == ANALOG_HOME_FACE)
        a.settingsPosition = PaletteActivity.SettingsPosition("home", "カレンダー")
        a.setContent {
            androidx.compose.runtime.key("calendar setting") {
                RinmadoTheme(Appearance.Light, Palette.Paper) { SettingsScreen(a, emptyList(), "home", {}, {}) }
            }
        }
        settle()
        action(a, "ホームのカレンダー")()
        settle()
        check(a.prefs.getBoolean(HOME_CALENDAR, false))
        check(LayoutOptions(a).calendar)
    }

    @Test fun homeInformationKeepsRecommendationsAndKeysWithoutVerticalScroll() = withActivity { a ->
        val clock = java.time.ZonedDateTime.parse("2026-12-22T07:42:00+09:00")
        val entries = (1..24).map { n -> DeviceIndex.Entry("fixture$n", "見本$n", "",
            DeviceIndex.Kind.APP, null, null) }
        val catalog = Catalog.Data(entries, entries, null, "default", false)
        a.info.update("通常", null, clock)
        a.setContent {
            RinmadoTheme(Appearance.Light, Palette.Paper) {
                HomeScreen(a, HomeState(), LayoutOptions(ANALOG_HOME_FACE, false, 3, 24, 4, true),
                    catalog, androidx.compose.ui.Modifier, 0)
            }
        }
        settle()
        val root = (a.window.decorView as android.view.ViewGroup).descendants
            .filterIsInstance<RootForTest>().first().semanticsOwner.rootSemanticsNode
        fun nodes(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::nodes)
        val all = nodes(root)
        val descriptions = all.flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
        val texts = all.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { value -> value.text } }
        check(descriptions.any { it.startsWith("アナログ時計") })
        check(descriptions.any { it.startsWith("カレンダー") })
        check(texts.any { it.startsWith("見本") } && "見本24" !in texts)
        check(all.none { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null })
        val firstKey = checkNotNull(all.firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { value -> value.equals("a", true) } == true
        }) { "Key descriptions: $descriptions" }
        check(firstKey.config[SemanticsActions.OnClick].action!!.invoke())
        check(a.home.state.value.value.text.equals("a", true))
    }

    @Test fun homeProjectionFitsWithoutDiscardingOffscreenWidgetPlacement() = withActivity { a ->
        val saved = "grid3:3:76\nlight\t0\t2\t1\t1\nsound\t1\t6\t1\t1"
        a.prefs.edit().putString(BoardViewModel.CURRENT, saved).commit()
        a.widgets.model.reload()
        val placement = HomePlacement(false)
        a.setContent {
            RinmadoTheme(Appearance.Light, Palette.Paper) {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.fillMaxWidth().height(240.dp)
                ) { HomeWidgets(placement, a.widgets) {} }
            }
        }
        settle()
        check(placement.end == 3) { "Unexpected viewport end: ${placement.end}" }
        check(a.prefs.getString(BoardViewModel.CURRENT, null) == saved)
        check(a.widgets.data?.items?.size == 2)
    }

    @Test fun directWidgetSelectionDoesNotJumpToReplacementAtTheSameIndex() = withActivity(resume = true) { a ->
        fun load(keys: List<String>) {
            val saved = "grid3:3:76\n" + keys.mapIndexed { i, key -> "$key\t$i\t0\t1\t1" }.joinToString("\n")
            check(a.prefs.edit().putString(BoardViewModel.CURRENT, saved).commit())
            a.widgets.model.reload()
        }
        load(listOf("light", "sound"))
        a.page = Page.Board
        val placement = HomePlacement(false, Page.Board)
        a.setContent {
            RinmadoTheme(Appearance.Light, Palette.Paper) { HomeWidgets(placement, a.widgets) {} }
        }
        settle()
        placement.select(0, checkNotNull(a.widgets.data).items[0])
        settle()
        check(placement.selected == 0)
        load(listOf("sound", "light"))
        settle()
        check(placement.selected == -1) { "Selection moved to a different widget after reload" }
    }

    @Test fun directBoardDragScrollsAndCancelPreservesSavedGrid() = withActivity(resume = true) { a ->
        val saved = "grid3:3:76\nlight\t0\t2\t1\t1\nsound\t1\t6\t1\t1"
        a.prefs.edit().putString(BoardViewModel.CURRENT, saved).commit()
        a.widgets.model.reload()
        a.page = Page.Board
        val placement = HomePlacement(false, Page.Board)
        val scroll = androidx.compose.foundation.ScrollState(0)
        a.setContent {
            RinmadoTheme(Appearance.Light, Palette.Paper) {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.fillMaxWidth().height(240.dp).verticalScroll(scroll)
                ) { HomeWidgets(placement, a.widgets, scroll = scroll) {} }
            }
        }
        settle()
        val touch = (a.window.decorView as android.view.ViewGroup).descendants.first { it is RootForTest }
        placement.select(0, checkNotNull(a.widgets.data).items[0])
        settle()
        val x = a.widgets.cell / 2f
        val y = 190f
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, at: Float) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, at, 0)
            try { touch.dispatchTouchEvent(event) } finally { event.recycle() }
        }
        send(MotionEvent.ACTION_DOWN, y)
        settle(40)
        send(MotionEvent.ACTION_MOVE, 232f)
        repeat(60) {
            if (scroll.value == 0) { Thread.sleep(20); settle(20) }
        }
        check(scroll.value > 0) { "Edge drag did not scroll: value=${scroll.value}, max=${scroll.maxValue}, viewport=${scroll.viewportSize}, preview=${placement.preview}, selection=${placement.selected}, cell=${a.widgets.cell}" }
        check(placement.preview != null)
        send(MotionEvent.ACTION_CANCEL, 232f)
        settle()
        check(placement.preview == null)
        check(a.prefs.getString(BoardViewModel.CURRENT, null) == saved)
    }

    @Test fun edgeScrollOnlyFollowsVerticalMovementOrResize() {
        val viewport = 700
        val band = 48f
        check(widgetScrollDirection(BoardGrid.MOVE, 40f, viewport, band) == -1)
        check(widgetScrollDirection(BoardGrid.MOVE, 350f, viewport, band) == 0)
        check(widgetScrollDirection(BoardGrid.BOTTOM, 665f, viewport, band) == 1)
        check(widgetScrollDirection(BoardGrid.RIGHT, 690f, viewport, band) == 0)
        check(widgetScrollDirection(BoardGrid.MOVE, 0f, 0, band) == 0)
    }

    @Test fun moveAfterHomeReopensUsesTheNewPlacement() = changeWidgetAfterReopen(resize = false)

    @Test fun resizeAfterHomeReopensUsesTheNewPlacement() = changeWidgetAfterReopen(resize = true)

    @Test fun cancelAfterHomeReopensClearsOnlyThePreview() = changeWidgetAfterReopen(resize = false, cancel = true)

    private fun changeWidgetAfterReopen(resize: Boolean, cancel: Boolean = false) = withActivity(resume = true) { a ->
        val old = HomePlacement(false)
        val current = mutableStateOf(old)
        a.setContent {
            RinmadoTheme(Appearance.Light, Palette.Paper) {
                HomeWidgets(current.value, a.widgets) {}
            }
        }
        settle()
        val grid = checkNotNull(a.widgets.data)
        val cell = a.widgets.cell.toFloat()
        val touch = (a.window.decorView as android.view.ViewGroup).descendants
            .first { it is RootForTest }
        // Re-entering Home can replace the gesture owner without changing the grid or cell width.
        val fresh = HomePlacement(false)
        current.value = fresh
        settle()
        check(a.widgets.data === grid && cell > 0)
        val x = if (resize) 2 * cell - 10f else 1.5f * cell
        val y = grid.heightDp / 2f // mdpi
        fresh.select(1, grid.items[1])
        settle()
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, at: Float) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, at, y, 0)
            try { touch.dispatchTouchEvent(event) } finally { event.recycle() }
        }
        send(MotionEvent.ACTION_DOWN, x)
        settle(40)
        check(fresh.selected == 1)
        send(MotionEvent.ACTION_MOVE, x + cell)
        settle(80)
        val preview = fresh.preview
        send(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, x + cell)
        settle()
        val target = grid.items[1].at(if (resize) 1 else 2, 0, if (resize) 2 else 1, 1)
        val expected = if (cancel) grid.items[1] else target
        check(a.widgets.data?.items?.get(1) == expected) { "Drop lost after Home reopened" }
        check(preview == target && fresh.preview == null && old.preview == null)
        a.widgets.model.reload()
        check(a.widgets.data?.items?.get(1) == expected)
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
