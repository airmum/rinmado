package app.rinmado.palette

import android.os.Looper
import androidx.core.view.descendants
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.TextFieldValue
import app.rinmado.palette.DeviceIndex.Entry
import app.rinmado.palette.DeviceIndex.Kind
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
class ScreenMatrixTest {
    @Test fun wallpaperThemeForLauncherAndHomeOnly() {
        val c = RuntimeEnvironment.getApplication()
        for (type in listOf(PaletteActivity::class.java, HomeActivity::class.java, PaletteActivity.SearchShortcut::class.java)) {
            val activity = c.packageManager.getActivityInfo(android.content.ComponentName(c, type), 0)
            val theme = c.resources.newTheme().apply { applyStyle(activity.themeResource, true) }
            val attrs = theme.obtainStyledAttributes(intArrayOf(android.R.attr.windowShowWallpaper))
            try {
                check(attrs.getBoolean(0, false) == (type != PaletteActivity.SearchShortcut::class.java))
            } finally {
                attrs.recycle()
            }
        }
    }

    @Test fun previewCanBeCancelledBeforeAConfirmedBack() {
        val controller = Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup()
        val a = controller.get()
        val dispatcher = a.onBackPressedDispatcher
        val main = shadowOf(Looper.getMainLooper())
        var visible = false
        var commits = 0
        try {
            a.setContent {
                RinmadoTheme(Appearance.Light, Palette.Brand) {
                    PredictivePage(true, { commits++ }, destination = {
                        DisposableEffect(Unit) {
                            visible = true
                            onDispose { visible = false }
                        }
                    }) { Box(Modifier.fillMaxSize()) }
                }
            }
            main.idleFor(350, TimeUnit.MILLISECONDS)
            for (cancel in listOf(true, false)) {
                val edge = if (cancel) androidx.activity.BackEventCompat.EDGE_LEFT else androidx.activity.BackEventCompat.EDGE_RIGHT
                dispatcher.dispatchOnBackStarted(androidx.activity.BackEventCompat(0f, 0f, 0f, edge))
                dispatcher.dispatchOnBackProgressed(androidx.activity.BackEventCompat(0f, 0f, 0.6f, edge))
                main.idleFor(250, TimeUnit.MILLISECONDS)
                check(visible && commits == 0)
                if (cancel) dispatcher.dispatchOnBackCancelled() else dispatcher.onBackPressed()
                main.idleFor(250, TimeUnit.MILLISECONDS)
                check(!visible && commits == if (cancel) 0 else 1)
            }
        } finally {
            controller.pause().stop().destroy()
            main.idle()
        }
    }

    @Test fun settingsBackUsesTheCurrentParentAfterEnteringAGroup() {
        RuntimeEnvironment.setQualifiers("ja-rJP-w360dp-h800dp-port-notnight-mdpi")
        val controller = Robolectric.buildActivity(PaletteActivity::class.java).create().start().visible()
        val a = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        var exits = 0
        try {
            a.page = Page.Settings
            a.setContent {
                RinmadoTheme(Appearance.Light, Palette.Brand) {
                    PredictivePage(true, { exits++ }, destination = {}) {
                        SettingsScreen(a, emptyList(), "", { exits++ }, {})
                    }
                }
            }
            fun settle() = main.idleFor(350, TimeUnit.MILLISECONDS)
            settle()
            val root = (a.window.decorView as android.view.ViewGroup).descendants
                .filterIsInstance<androidx.compose.ui.node.RootForTest>().first()
            fun find(text: String): SemanticsNode? {
                fun visit(n: SemanticsNode): SemanticsNode? {
                    if (n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true) return n
                    return n.children.firstNotNullOfOrNull { visit(it) }
                }
                return visit(root.semanticsOwner.rootSemanticsNode)
            }
            val row = checkNotNull(find("通知"))
            check(row.config[SemanticsActions.OnClick].action!!.invoke())
            settle()
            repeat(24) {
                if (find("アプリ別の通知表示") == null) {
                    Thread.sleep(10)
                    main.idleFor(16, TimeUnit.MILLISECONDS)
                }
            }
            fun texts(n: SemanticsNode): List<String> =
                n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.children.flatMap(::texts)
            check(find("アプリ別の通知表示") != null) { "Notification group: ${texts(root.semanticsOwner.rootSemanticsNode)}" }
            a.onBackPressedDispatcher.onBackPressed()
            settle()
            check(exits == 0 && find("おすすめと学習") != null) { "Back skipped the settings index" }
            a.onBackPressedDispatcher.onBackPressed()
            settle()
            check(exits == 1)
        } finally {
            controller.stop().destroy()
            main.idle()
        }
    }

    @Test fun reducedMotionSnaps() {
        val spec = motionTween<Float>(Duration.long4, Ease.standard, 0f)
        check(spec is androidx.compose.animation.core.SnapSpec<*>)
    }

    @Test fun coverLight() = render(360, 800, false)
    @Test fun coverDark() = render(360, 800, true)
    @Test fun insideLight() = render(820, 760, false)
    @Test fun insideDark() = render(820, 760, true)
    @Test fun shortLight() = render(780, 360, false)
    @Test fun shortDark() = render(780, 360, true)

    @Test fun twoInkHomes() {
        themedHomes(Palette.Riso)
        for (dark in listOf(false, true)) render(780, 360, dark, Palette.Riso)
    }

    @Test fun signalHomes() = themedHomes(Palette.Signal)

    @Test fun instrumentHomesAndWorkflows() {
        themedHomes(Palette.Instrument)
        for (dark in listOf(false, true)) render(780, 360, dark, Palette.Instrument)
    }

    private fun themedHomes(palette: Palette) {
        for (dark in listOf(false, true)) {
            render(360, 800, dark, palette)
            render(820, 760, dark, palette)
        }
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun render(width: Int, height: Int, dark: Boolean, palette: Palette = Palette.Paper) {
        val mode = if (dark) "night" else "notnight"
        val orientation = if (width > height) "land" else "port"
        val clock = ZonedDateTime.of(2026, 12, 22, 7, 42, 0, 0, java.time.ZoneId.systemDefault())
        val entries = listOf("カレンダー", "カメラ", "時計", "電卓", "連絡先", "地図").map {
            Entry(it, it, "", Kind.APP, null, null)
        }
        val calendar = Entry("event", "10時　打ち合わせ", "", Kind.EVENT, null, null)
        val data = Catalog.Data(entries, entries.take(4), calendar, "default", false)
        val sample = NoticeListener.Item("demo", "app.sample", clock.toInstant().toEpochMilli(), "配送",
            "お届け予定", "本日お届けします", "本日お届けします", "", true, true, true)
        val idle = HomeState()
        val result = HomeState(TextFieldValue("ka"), entries.take(2))
        for (scale in if (palette != Palette.Paper || height < 480) listOf(1f, 2f) else listOf(1f, 1.3f, 2f)) {
            RuntimeEnvironment.setQualifiers("ja-rJP-w${width}dp-h${height}dp-$orientation-$mode-mdpi")
            RuntimeEnvironment.setFontScale(scale)
            val folder = previewFile("screens/${width}-$mode-$scale")
            val controller = Robolectric.buildActivity(PaletteActivity::class.java).create().start().visible()
            val a = controller.get()
            val main = shadowOf(Looper.getMainLooper())
            try {
                a.prefs.edit().putInt("theme", if (dark) 2 else 1).apply()
                a.info.update(sceneChip(Habits.DEFAULT_SCENE, "通常", "よく開く順"), calendar, clock)
                a.notices.accept(listOf(sample), autoAdvance = false)
                a.notices.select(sample.identity)
                val layout = LayoutOptions(a)
                var screen by mutableStateOf<(@Composable () -> Unit)?>(null)
                var composed: String? = null
                a.setContent {
                    check(LocalDensity.current.fontScale == scale && LocalWindowInfo.current.containerSize.width == width)
                    RinmadoTheme(if (dark) Appearance.Dark else Appearance.Light, palette) {
                        Surface(Modifier.fillMaxSize()) { Box { screen?.invoke() } }
                    }
                }
                fun capture(name: String, content: @Composable () -> Unit) {
                    composed = null
                    screen = {
                        content()
                        SideEffect { composed = name }
                    }
                    main.idleFor(850, TimeUnit.MILLISECONDS)
                    repeat(20) {
                        if (composed != name) { Thread.sleep(10); main.idleFor(16, TimeUnit.MILLISECONDS) }
                    }
                    check(composed == name) { "Preview did not compose: $name at $width/$height scale $scale" }
                    main.idleFor(250, TimeUnit.MILLISECONDS)
                    captureScreenRoboImage(File(folder, "$name.png"))
                    screen = null
                    main.idle()
                }
                @Composable fun home(state: HomeState) = HomeScreen(a, state, layout, data, Modifier, 0)
                if (palette != Palette.Paper) {
                    capture(palette.name) { home(idle) }
                    if (palette in listOf(Palette.Signal, Palette.Riso, Palette.Instrument)) capture("${palette.name}Instruments") {
                        HomeScreen(a, idle, layout.copy(face = ANALOG_HOME_FACE, calendar = true), data, Modifier, 0)
                    }
                    if (palette == Palette.Riso || palette == Palette.Instrument || width == 360 && scale == 1f)
                        capture("${palette.name}Search") { home(result) }
                    if (palette == Palette.Riso && width == 360) {
                        capture("RisoFn") { home(idle.copy(mode = app.rinmado.palette.ui.components.AbcKeyboardMode.Fn)) }
                        capture("RisoEmpty") { home(HomeState(TextFieldValue("zzz"))) }
                        a.prefs.edit().putInt("palette", palette.pref).apply()
                        capture("RisoSettings") { SettingsScreen(a, entries, "home", {}, {}) }
                        a.prefs.edit().remove("palette").apply()
                    }
                    if (palette == Palette.Instrument && width == 360) {
                        capture("InstrumentFn") { home(idle.copy(mode = app.rinmado.palette.ui.components.AbcKeyboardMode.Fn)) }
                        capture("InstrumentApps") { Library(a, entries) }
                        capture("InstrumentNotices") { home(idle); NoticeSheet(a, true, {}, {}) }
                        a.prefs.edit().putInt("palette", palette.pref).apply()
                        capture("InstrumentSettings") { SettingsScreen(a, entries, "home", {}, {}) }
                        a.prefs.edit().remove("palette").apply()
                    }
                    if (width == 360 && scale == 1f && palette == Palette.Signal)
                        capture("SignalFn") { home(idle.copy(mode = app.rinmado.palette.ui.components.AbcKeyboardMode.Fn)) }
                    if ((palette == Palette.Riso || palette == Palette.Instrument) && scale == 1f) {
                        a.prefs.edit().putBoolean("home.clearKeys", true).apply()
                        capture("${palette.name}ClearWallpaper") {
                            val fixture = androidx.compose.material3.MaterialTheme.colorScheme.inverseSurface
                            CompositionLocalProvider(LocalWallpaperContrast provides wallpaperContrast(fixture.luminance() > .5f)) {
                                Surface(color = fixture) {
                                    HomeScreen(a, idle, layout.copy(wall = 4), data, Modifier, 0)
                                }
                            }
                        }
                        a.prefs.edit().remove("home.clearKeys").apply()
                    }
                    if (width == 820 && scale == 1f) {
                        a.prefs.edit().putBoolean("boardLeft", false).apply()
                        capture("${palette.name}WallpaperRight") {
                            val fixture = androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer
                            CompositionLocalProvider(LocalWallpaperContrast provides wallpaperContrast(fixture.luminance() > .5f)) {
                                Surface(color = fixture) {
                                    HomeScreen(a, idle, layout.copy(wall = 4), data, Modifier, 0)
                                }
                            }
                        }
                        a.prefs.edit().remove("boardLeft").apply()
                    }
                    continue
                }
                capture("Home") { home(idle) }
                if (scale != 1.3f) capture("HomeInstruments") {
                    HomeScreen(a, idle, layout.copy(face = ANALOG_HOME_FACE, calendar = true), data, Modifier, 0)
                }
                if (height >= 480) capture("Wallpaper") {
                    val fixture = androidx.compose.material3.MaterialTheme.colorScheme.tertiaryContainer
                    CompositionLocalProvider(LocalWallpaperContrast provides wallpaperContrast(fixture.luminance() > .5f)) {
                        Surface(color = fixture) { HomeScreen(a, idle, layout.copy(wall = 4), data, Modifier, 0) }
                    }
                }
                if (scale == 1f) {
                    a.prefs.edit().putBoolean("home.clearKeys", true).apply()
                    capture("ClearSolid") { home(idle) }
                    capture("ClearKeys") {
                        val fixture = androidx.compose.material3.MaterialTheme.colorScheme.tertiaryContainer
                        CompositionLocalProvider(LocalWallpaperContrast provides wallpaperContrast(fixture.luminance() > .5f)) {
                            Surface(color = fixture) { HomeScreen(a, idle, layout.copy(wall = 4), data, Modifier, 0) }
                        }
                    }
                    if (width == 820) {
                        val fn = idle.copy(mode = app.rinmado.palette.ui.components.AbcKeyboardMode.Fn)
                        for ((name, state) in listOf("WallpaperFn" to fn, "WallpaperSearch" to result)) {
                            capture(name) {
                                // A photo changes the backdrop, not the home content color.
                                val colors = androidx.compose.material3.MaterialTheme.colorScheme
                                CompositionLocalProvider(LocalWallpaperContrast provides wallpaperContrast(colors.inverseSurface.luminance() > .5f)) {
                                    Surface(color = colors.inverseSurface, contentColor = colors.onSurface) {
                                        HomeScreen(a, state, layout.copy(wall = 4), data, Modifier, 0)
                                    }
                                }
                            }
                        }
                    }
                    a.prefs.edit().remove("home.clearKeys").apply()
                }
                capture("Results") { home(result) }
                if (height < 480) {
                    capture("Settings") { SettingsScreen(a, entries, "", {}, {}) }
                    capture("WidgetCatalog") { BuiltinCatalog(4) { _, _ -> } }
                    capture("Empty") { home(HomeState(TextFieldValue("zzz"))) }
                    capture("Fn") { home(idle.copy(mode = app.rinmado.palette.ui.components.AbcKeyboardMode.Fn)) }
                    capture("KeyboardOnly") { SearchLayer(a, idle, entries, 0) }
                    capture("SearchLayer") { SearchLayer(a, result, entries, 0) }
                    continue
                }
                capture("Apps") { Library(a, entries) }
                capture("Settings") { SettingsScreen(a, entries, "", {}, {}) }
                if (scale == 1f || scale == 2f) {
                    a.prefs.edit().putInt("face", ANALOG_HOME_FACE).putBoolean(HOME_CALENDAR, true).apply()
                    a.settingsPosition = PaletteActivity.SettingsPosition("home", "カレンダー")
                    capture("HomeInformationSettings") { SettingsScreen(a, entries, "home", {}, {}) }
                    a.settingsPosition = null
                    a.prefs.edit().remove("face").remove(HOME_CALENDAR).apply()
                    capture("WidgetSettings") { SettingsScreen(a, entries, "widgets", {}, {}) }
                    capture("WidgetCatalog") { BuiltinCatalog(4) { _, _ -> } }
                    a.settingsPosition = PaletteActivity.SettingsPosition("", "ウィジェット")
                    capture("SettingsSearch") { SettingsScreen(a, entries, "", {}, {}) }
                    a.settingsPosition = null
                }
                capture("Detail") {
                    NoticePage(a, {}, {}) { HomeScreen(a, idle, layout, data, Modifier, 0, preview = true) }
                }
                capture("Fn") { home(idle.copy(mode = app.rinmado.palette.ui.components.AbcKeyboardMode.Fn)) }
                capture("Empty") { home(HomeState(TextFieldValue("zzz"))) }
                capture("DeviceIme") { home(result.copy(ime = true)) }
                capture("Notices") { home(idle); NoticeSheet(a, true, {}, {}) }
                capture("Edit") { home(idle); EditHome(a, layout, preview = {}) }
                capture("Scenes") { SettingsScreen(a, entries, "scenes", {}, {}) }
                capture("NoticeSettings") { SettingsScreen(a, entries, "notifications", {}, {}) }
                a.prefs.edit().putBoolean("shortcut.clear", false).apply()
                capture("Hint") { SearchLayer(a, HomeState(), entries, 0) }
                a.prefs.edit().remove("shortcut.clear").apply()
                if (scale == 1f) capture("KeyboardOnly") { SearchLayer(a, HomeState(), entries, 0) }
                capture("SearchLayer") { SearchLayer(a, result, entries, 0) }
                a.page = Page.Board
                capture("Parts") {
                    androidx.compose.foundation.layout.Column {
                        BoardPart("clock", "07:42", null, 0, clock)
                        BoardPart("agenda", "打ち合わせ", "10:00", 0, clock)
                        BoardPart("camera", "カメラ", null, 0, clock)
                        BoardPart("notices", "通知", null, 7, clock)
                    }
                }
                capture("Board") { BoardScreen(a.widgets) {} }
                a.widgets.discard()
            } finally {
                controller.stop().destroy()
                main.idle()
            }
        }
    }
}
