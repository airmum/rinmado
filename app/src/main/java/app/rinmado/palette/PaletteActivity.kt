package app.rinmado.palette

import androidx.core.content.edit

import android.content.*
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.*
import app.rinmado.palette.DeviceIndex.Entry
import app.rinmado.palette.DeviceIndex.Kind
import app.rinmado.palette.ui.components.InlineMessageData
import app.rinmado.palette.ui.theme.*

internal enum class Page { Home, Apps, Detail, Settings, Board }
internal enum class Overlay { More, Notices, Edit, Web, Options, Alias, Forget, Fn, Torch }

open class PaletteActivity : ComponentActivity() {
    class SearchShortcut : PaletteActivity()

    val prefs by lazy { getSharedPreferences("rinmado", MODE_PRIVATE) }
    internal val home by viewModels<HomeViewModel>()
    internal val info by viewModels<InfoViewModel>()
    internal val notices by viewModels<NoticeViewModel>()
    internal val model by lazy { home.bind(Catalog(this, prefs)) }
    internal lateinit var widgets: WidgetBoard
    private val controls by lazy { QuickControls(this) }
    internal val layer get() = this is SearchShortcut
    internal var page by mutableStateOf(Page.Home)
    private var currentOverlay by mutableStateOf<Overlay?>(null)
    internal var overlay: Overlay?
        get() = currentOverlay
        set(value) {
            if (value != null) home.cancelEnter()
            currentOverlay = value
        }
    internal var group by mutableStateOf("")
    internal var selectedApp by mutableStateOf<Entry?>(null)
    internal var learning by mutableStateOf("")
    internal var fnKey by mutableStateOf("")
    internal var revision by mutableIntStateOf(0)
    internal var message by mutableStateOf<InlineMessageData?>(null)
    internal var session by mutableIntStateOf(0)
    private var stopShortcutMonitor: Runnable? = null
    private fun syncShortcutMonitor() {
        if (!active || !prefs.getBoolean(SearchExpansion.SHORTCUTS, false) || !SearchExpansion.shortcutAccess(this)) {
            stopShortcutMonitor?.let { runCatching { it.run() } }
            stopShortcutMonitor = null
        } else if (stopShortcutMonitor == null) {
            stopShortcutMonitor = SearchExpansion.observeShortcuts(application) { if (active) home.reload() }
        }
    }
    private var active = false
    private var stopSceneMonitor: (() -> Unit)? = null
    private val guard = Runnable { secure() }
    // Camera enumeration is unrelated to the first key or the notification guard.
    // QuickControls.light() can still start monitoring immediately if invoked first.
    private val prepareControls = Runnable { if (active) controls.start() }
    private var launched = false
    private var externalInFlight = false
    private var serial = 0
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    model.nextScreen()
                    notices.pause()
                    reset()
                    if (layer) finish()
                }
                Intent.ACTION_USER_PRESENT -> if (active) {
                    syncShortcutMonitor()
                    if (!layer) { secure(); notices.resume(this@PaletteActivity) }
                }
                Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                    info.tick()
                    if (active && !home.state.value.editing) home.reload(clockTick = true)
                }
                else -> {
                    if (intent.action == Intent.ACTION_PACKAGE_REMOVED &&
                        !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) {
                        intent.data?.schemeSpecificPart?.let { pkg ->
                            prefs.edit {
                                // Keep stricter choices across reinstall, never carry over a body opt-in.
                                if (NoticeListener.level(prefs, pkg) == 2) remove(NoticeListener.LEVEL + pkg)
                                NoticeLearning.forget(this, pkg)
                                for ((key, value) in prefs.all) {
                                    if ((key.startsWith("fn.") || key.startsWith("gesture.") || key == "clockApp")
                                        && value is String && KeyInput.belongsTo(value, pkg)) remove(key)
                                }
                            }
                        }
                    }
                    AppCatalog.invalidate()
                    RecommendedWidget.refresh(this@PaletteActivity)
                    changed()
                }
            }
        }
    }
    private fun secure() {
        if (!layer && NoticeListener.permitted(this)) window.addFlags(FLAG_SECURE)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A null window background alone leaves the hardware buffer opaque on API 35.
        window.setFormat(android.graphics.PixelFormat.TRANSLUCENT)
        enableEdgeToEdge()
        setRecentsScreenshotEnabled(false)
        secure()
        window.decorView.filterTouchesWhenObscured = true
        SettingsMigration.upgrade(prefs)
        model
        widgets = WidgetBoard(this)
        registerReceiver(receiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }, RECEIVER_NOT_EXPORTED)
        registerReceiver(receiver, IntentFilter().apply {
            addDataScheme("package")
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
        }, RECEIVER_NOT_EXPORTED)
        if (widgets.editing) page = Page.Board else if (savedInstanceState == null) begin(intent)
        setContent {
            val version = revision
            RinmadoTheme(Appearance.from(prefs.getInt("theme", 1)), Palette.from(prefs.getInt("palette", 2))) {
                RinmadoApp(this, version)
            }
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        begin(intent)
    }
    private fun begin(intent: Intent) {
        reset()
        when (intent.action) {
            RecommendedWidget.SETTINGS -> settings("widgets")
            PaletteWidgets.PIN_SETUP -> settings("suggestions")
        }
    }
    override fun onResume() {
        super.onResume()
        active = true
        syncShortcutMonitor()
        stopSceneMonitor = SceneConnections.observe(application, ::changed)
        externalInFlight = false
        if (launched) reset()
        secure()
        if (!layer) { NoticeListener.observers.add(guard); notices.resume(this) }
        info.tick()
        // resume() already pulled the allowed notification snapshot.
        revision++
        home.reload()
        window.decorView.post(prepareControls)
    }
    override fun onPause() {
        active = false
        syncShortcutMonitor()
        stopSceneMonitor?.invoke()
        stopSceneMonitor = null
        home.cancelEnter()
        NoticeListener.observers.remove(guard)
        window.decorView.removeCallbacks(prepareControls)
        controls.stop()
        notices.pause()
        super.onPause()
    }
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (layer && page == Page.Home) finish()
    }
    override fun onDestroy() {
        unregisterReceiver(receiver)
        super.onDestroy()
    }
    @Deprecated("Widget provider result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!widgets.result(requestCode, resultCode, data)) super.onActivityResult(requestCode, resultCode, data)
    }
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if ((event.flags and MotionEvent.FLAG_WINDOW_IS_OBSCURED) != 0) return false
        notices.touch(event.actionMasked)
        return super.dispatchTouchEvent(event)
    }
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        handleHomeKey(event) || super.onKeyDown(keyCode, event)

    // Compose may focus a keyboard button and treat Enter as a click before Activity.onKeyDown.
    internal fun handleHomeKey(event: KeyEvent): Boolean {
        if (page == Page.Home && overlay == null && !home.state.value.ime &&
            !event.isCtrlPressed && !event.isAltPressed) {
            if (event.action != KeyEvent.ACTION_DOWN) return event.action == KeyEvent.ACTION_UP &&
                (event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)
            when (event.keyCode) {
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> if (event.repeatCount == 0) enter()
                KeyEvent.KEYCODE_DEL -> home.type("")
                KeyEvent.KEYCODE_DPAD_UP -> home.select(1)
                KeyEvent.KEYCODE_DPAD_DOWN -> home.select(-1)
                else -> if (event.isPrintingKey && event.unicodeChar > 0)
                    home.type(String(Character.toChars(event.unicodeChar))) else return false
            }
            return true
        }
        return false
    }
    fun changed() {
        revision++
        if (!active) return
        syncShortcutMonitor()
        secure()
        if (!layer) notices.refresh(this)
        home.reload()
    }
    fun say(text: String) { message = InlineMessageData((++serial).toString(), text) }
    fun requestTorchPermission() { overlay = Overlay.Torch }
    internal fun launchOnce(start: () -> Boolean): Boolean {
        if (!active || externalInFlight || launched) return false
        externalInFlight = true
        home.cancelEnter()
        val started = try { start() } catch (_: RuntimeException) {
            say("開けませんでした")
            false
        }
        if (!started) externalInFlight = false
        return started
    }

    fun launch(intent: Intent): Boolean = launchOnce {
        startActivity(intent)
        true
    }

    internal fun reset() {
        boardReturnToSettings = false
        boardAddOnEntry = false
        settingsPosition = null
        if (widgets.editing) widgets.discard()
        page = Page.Home
        group = ""
        overlay = null
        session++
        learning = ""
        selectedApp = null
        launched = false
        message = null
        home.reset(layer && !prefs.getBoolean("shortcutABC", true))
    }
    internal data class SettingsPosition(val page: String, val query: String, val scroll: Int = 0)
    internal var settingsPosition: SettingsPosition? = null
    internal var boardReturnToSettings = false
        private set
    internal var moreIncludesLibrary: Boolean = false
    internal var boardFrom: Int? = null
        private set
    internal var boardAddOnEntry by mutableStateOf(false)

    internal fun go(target: Page) {
        boardReturnToSettings = target == Page.Board && page == Page.Settings
        if (!boardReturnToSettings && target != Page.Settings) settingsPosition = null
        boardFrom = null
        boardAddOnEntry = false
        overlay = null
        home.cancelEnter()
        if (target != Page.Home) home.keyboard(app.rinmado.palette.ui.components.AbcKeyboardMode.Letters)
        page = target
    }
    internal fun addWidgetFromHome() {
        go(Page.Board)
        boardAddOnEntry = true
    }
    internal fun settings(initial: String = "") {
        settingsPosition = null
        group = initial
        go(Page.Settings)
    }
    internal fun closeBoard() {
        if (boardReturnToSettings) {
            if (widgets.editing) widgets.discard()
            go(Page.Settings)
        } else reset()
    }
    internal fun back() {
        when {
            overlay != null -> overlay = null
            page == Page.Board -> closeBoard()
            page == Page.Apps && learning.isNotEmpty() -> { learning = ""; go(Page.Home) }
            page != Page.Home -> reset()
            home.state.value.mode == app.rinmado.palette.ui.components.AbcKeyboardMode.Fn ->
                home.keyboard(app.rinmado.palette.ui.components.AbcKeyboardMode.Letters)
            layer -> finish()
            home.state.value.editing -> home.reset()
            this !is HomeActivity -> finish()
        }
    }
    internal fun open(entry: Entry) = launchEntry(entry, "")

    internal fun openSearchResult(entry: Entry, query: String) = launchEntry(entry, query)

    private fun launchEntry(entry: Entry, query: String) {
        if (launched || externalInFlight || !active) return
        if (entry.kind() == Kind.CALC) {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("計算結果", entry.title()))
            return
        }
        if (entry.kind() == Kind.APP) {
            // Selecting our own launcher inside HOME must not start a second task.
            if (!layer && entry.icon()?.packageName == packageName) {
                reset()
                return
            }
            if (!launchOnce { DeviceIndex.launchApp(this, entry.icon()) }) {
                say("起動できませんでした。アプリ情報で状態を確認してください")
                AppCatalog.invalidate()
                home.reload()
                return
            }
            if (prefs.getBoolean("rememberLaunches", true))
                home.record(entry, query) {
                    if (active && !isDestroyed) changed()
                }
        } else if (entry.kind() in listOf(Kind.SETTING, Kind.DORMANT_APP, Kind.SHORTCUT)) {
            if (!launchOnce { SearchExpansion.open(this, prefs, entry) }) {
                say("検索先を開けませんでした。現在の状態を確認してください")
                home.reload()
                return
            }
        } else if (!launch(entry.action())) return
        launched = true
        if (layer) finish()
    }
    internal fun web(query: String, link: java.net.URI) {
        val value = home.state.value.value
        if (value.composition != null || query.isBlank() || value.text != query) {
            say("現在の検索語を確認してください")
            return
        }
        if (launchOnce {
                WebBrowser.open(this, link).also { if (!it) say("ブラウザーを開けませんでした") }
            }) {
            launched = true
            if (layer) finish()
        }
    }
    internal fun chooseWeb(query: String) {
        val current = home.state.value
        if (page != Page.Home || overlay != null || current.value.text != query) return
        when {
            !current.committed -> say("検索する文字を確定してください")
            Destinations.order(prefs).isEmpty() && WebRequest.directLink(query) == null ->
                say("Web検索先が設定されていません")
            else -> overlay = Overlay.Web
        }
    }

    internal fun presentWebProvider(state: HomeState, provider: Int?) {
        if (page == Page.Home && overlay == null) home.presentWebProvider(state, provider)
    }

    internal fun enter() {
        val before = home.state.value
        val query = before.value.text
        // Auto-select the first provider only if the completed Web results were
        // already available when the user pressed Enter. A deferred local search
        // may still reveal an empty result and must offer the explicit chooser.
        val provider = if (before.completeMiss && !WebRequest.isLinkInput(query)) home.webProviderShown(before) else null
        home.enter submit@{ hit ->
            if (!active || page != Page.Home || overlay != null || home.state.value.value.text != query) return@submit
            if (hit != null) {
                openSearchResult(hit, query)
            } else if (home.state.value.completeMiss && home.state.value.value.text == query) {
                if (provider != null && Destinations.order(prefs).firstOrNull() == provider) {
                    web(query, java.net.URI.create(Destinations.all[provider].link(query)))
                } else chooseWeb(query)
            }
        }
    }
    internal fun perform(action: String) {
        when (action) {
            "light" -> controls.light()
            "sound" -> controls.sound()
            "volume" -> controls.volume()
            "camera" -> launch(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            "notices" -> if (layer) launch(Intent(this, PaletteActivity::class.java)) else overlay = Overlay.Notices
            "settings" -> settings()
            "agenda" -> info.state.value.agenda?.let(::open)
            "clock" -> {
                val id = prefs.getString("clockApp", "")
                home.apps.value?.all()?.find { it.id() == id }?.let(::open)
                    ?: launch(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS))
            }
            else -> home.apps.value?.all()?.find { it.id() == action }?.let(::open)
                ?: say("Fn と文字の長押しで登録できます")
        }
    }
    private fun gestureCode(i: Int): Int {
        val key = "gesture.$i"
        val code = prefs.getInt(key, intArrayOf(1, 12, 2, 3, 8)[i])
        return if (code == 0 && prefs.getBoolean("$key.system", false)) 12 else code
    }
    internal fun gestureOpensBoard(i: Int) = gestureCode(i) == 2

    internal fun gesture(i: Int) {
        val key = "gesture.$i"
        when (gestureCode(i)) {
            0 -> perform("notices")
            1 -> go(Page.Apps)
            2 -> { go(Page.Board); boardFrom = i }
            3 -> home.input(false, true)
            4 -> home.input(true)
            5 -> home.input(false)
            6 -> settings("scenes")
            7 -> settings()
            9 -> perform(prefs.getString("$key.app", "").orEmpty())
            10 -> controls.volume()
            11 -> overlay = Overlay.Edit
            12 -> if (!SystemShade.open(this)) say("画面の左上端から下にスワイプしてください")
        }
    }
    internal fun alias(entry: Entry, value: String) {
        prefs.edit { putString("alias:" + entry.id(), value.trim()) }
        AppCatalog.invalidate()
        changed()
    }
}
