package app.rinmado.palette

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
internal enum class Overlay { More, Notices, Edit, Web, Options, Alias, Fn, Torch }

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
    internal var overlay by mutableStateOf<Overlay?>(null)
    internal var group by mutableStateOf("")
    internal var selectedApp by mutableStateOf<Entry?>(null)
    internal var learning by mutableStateOf("")
    internal var fnKey by mutableStateOf("")
    internal var revision by mutableIntStateOf(0)
    internal var message by mutableStateOf<InlineMessageData?>(null)
    internal var session by mutableIntStateOf(0)
    private var active = false
    private val guard = Runnable { secure() }
    private var launched = false
    private var serial = 0
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    notices.pause()
                    reset()
                    if (layer) finish()
                }
                Intent.ACTION_USER_PRESENT -> if (active && !layer) { secure(); notices.resume(this@PaletteActivity) }
                Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                    info.tick()
                    if (active && !home.state.value.editing) home.reload()
                }
                else -> {
                    if (intent.action == Intent.ACTION_PACKAGE_REMOVED &&
                        !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) {
                        intent.data?.schemeSpecificPart?.let { pkg ->
                            val edit = prefs.edit().remove(NoticeListener.LEVEL + pkg)
                            for ((key, value) in prefs.all) {
                                if ((key.startsWith("fn.") || key.startsWith("gesture.") || key == "clockApp")
                                    && value is String && KeyInput.belongsTo(value, pkg)) edit.remove(key)
                            }
                            edit.apply()
                        }
                    }
                    AppCatalog.invalidate()
                    AppIcons.invalidate()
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
        if (!layer) window.setFormat(android.graphics.PixelFormat.TRANSLUCENT)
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
            RecommendedWidget.SETTINGS, PaletteWidgets.PIN_SETUP -> settings("suggestions")
        }
    }
    override fun onResume() {
        super.onResume()
        active = true
        if (launched) reset()
        secure()
        if (!layer) { NoticeListener.observers.add(guard); notices.resume(this) }
        controls.start()
        info.tick()
        changed()
    }
    override fun onPause() {
        active = false
        home.cancelEnter()
        NoticeListener.observers.remove(guard)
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
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (page == Page.Home && overlay == null && !home.state.value.ime &&
            event.action == KeyEvent.ACTION_DOWN && !event.isCtrlPressed && !event.isAltPressed) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> if (event.repeatCount == 0) enter()
                KeyEvent.KEYCODE_DEL -> home.type("")
                KeyEvent.KEYCODE_DPAD_UP -> home.select(if (layer) -1 else 1)
                KeyEvent.KEYCODE_DPAD_DOWN -> home.select(if (layer) 1 else -1)
                else -> if (event.isPrintingKey && event.unicodeChar > 0)
                    home.type(String(Character.toChars(event.unicodeChar))) else return super.dispatchKeyEvent(event)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }
    fun changed() {
        revision++
        if (!active) return
        secure()
        if (!layer) notices.refresh(this)
        home.reload()
    }
    fun say(text: String) { message = InlineMessageData((++serial).toString(), text) }
    fun requestTorchPermission() { overlay = Overlay.Torch }
    fun launch(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (_: RuntimeException) { say("開けませんでした"); false }

    internal fun reset() {
        if (widgets.editing) widgets.discard()
        page = Page.Home
        group = ""
        overlay = null
        session++
        learning = ""
        selectedApp = null
        launched = false
        message = null
        home.reset(layer && !prefs.getBoolean("shortcutABC", false))
    }
    internal fun go(target: Page) {
        overlay = null
        home.cancelEnter()
        if (target != Page.Home) home.keyboard(app.rinmado.palette.ui.components.AbcKeyboardMode.Letters)
        page = target
    }
    internal fun settings(initial: String = "") {
        group = initial
        go(Page.Settings)
    }
    internal fun back() {
        when {
            overlay != null -> overlay = null
            page == Page.Apps && learning.isNotEmpty() -> { learning = ""; go(Page.Home) }
            page != Page.Home -> reset()
            home.state.value.mode == app.rinmado.palette.ui.components.AbcKeyboardMode.Fn ->
                home.keyboard(app.rinmado.palette.ui.components.AbcKeyboardMode.Letters)
            layer -> finish()
            home.state.value.editing -> home.reset()
            this !is HomeActivity -> finish()
        }
    }
    internal fun open(entry: Entry) {
        if (launched || !active) return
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
            if (!DeviceIndex.launchApp(this, entry.icon())) {
                say("起動できませんでした。アプリ情報で状態を確認してください")
                AppCatalog.invalidate()
                home.reload()
                return
            }
            if (prefs.getBoolean("rememberLaunches", true))
                home.record(entry, if (page == Page.Apps) "" else home.state.value.value.text)
        } else if (!launch(entry.action())) return
        launched = true
        if (layer) finish()
    }
    internal fun web(link: java.net.URI) {
        if (WebBrowser.open(this, link)) {
            launched = true
            if (layer) finish()
        } else say("ブラウザーを開けませんでした")
    }
    internal fun enter() = home.enter submit@{ hit ->
        if (!active || page != Page.Home || overlay != null) return@submit
        if (hit != null) open(hit) else Destinations.order(prefs).firstOrNull()?.let {
            web(java.net.URI.create(Destinations.all[it].link(home.state.value.value.text)))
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
    internal fun gesture(i: Int) {
        val key = "gesture.$i"
        val code = prefs.getInt(key, intArrayOf(1, 12, 2, 3, 8)[i])
        when (if (code == 0 && prefs.getBoolean("$key.system", false)) 12 else code) {
            0 -> perform("notices")
            1 -> go(Page.Apps)
            2 -> go(Page.Board)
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
        prefs.edit().putString("alias:" + entry.id(), value.trim()).apply()
        AppCatalog.invalidate()
        changed()
    }
}
