@file:Suppress("DEPRECATION")

package app.rinmado.palette

import android.app.*
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.service.notification.NotificationListenerService
import android.service.notification.NotificationListenerService.Ranking
import android.service.notification.NotificationListenerService.RankingMap
import android.service.notification.StatusBarNotification
import android.view.ViewGroup
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.activity.compose.setContent
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.view.descendants
import app.rinmado.palette.ui.theme.Appearance
import app.rinmado.palette.ui.theme.Palette
import app.rinmado.palette.ui.theme.RinmadoTheme
import java.util.concurrent.TimeUnit
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowNotificationListenerService
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [NoticeProtectionTest.Ranks::class, NoticeProtectionTest.Listener::class])
class NoticeProtectionTest {
    // Robolectric supplies an empty ranking map and has no snooze recorder.
    @Implements(RankingMap::class)
    class Ranks {
        var onLookup: () -> Unit = {}

        @Implementation
        fun getRanking(key: String, out: Ranking): Boolean {
            onLookup()
            ReflectionHelpers.setField(out, "mImportance", NotificationManager.IMPORTANCE_DEFAULT)
            ReflectionHelpers.setField(out, "mMatchesInterruptionFilter", true)
            return key.isNotEmpty()
        }
    }

    @Implements(NotificationListenerService::class)
    class Listener : ShadowNotificationListenerService() {
        val snoozed = mutableListOf<Pair<String, Long>>()

        @Implementation
        fun snoozeNotification(key: String, millis: Long) {
            snoozed += key to millis
        }
    }

    private val app get() = RuntimeEnvironment.getApplication()
    private val pkg get() = app.packageName
    private val controller by lazy { Robolectric.buildService(NoticeListener::class.java).create() }
    private val service get() = controller.get()
    private val listener get() = shadowOf(service) as Listener
    private fun access(granted: Boolean) {
        shadowOf(app.getSystemService(NotificationManager::class.java)!!)
            .setNotificationListenerAccessGranted(ComponentName(app, NoticeListener::class.java), granted)
    }

    @Before fun connect() {
        app.getSharedPreferences("rinmado", 0).edit().putInt(NoticeListener.LEVEL + pkg, 2).apply()
        access(true)
        service.onListenerConnected()
        assertTrue(NoticeListener.ready(app))
    }

    @After fun disconnect() {
        controller.destroy()
        access(false)
    }

    private fun post(id: Int, text: CharSequence, time: Long = 1L, title: String = ""): String {
        fun intent(action: String, flags: Int) = PendingIntent.getActivity(
            app, id, Intent(app, PaletteActivity::class.java).setAction(action), flags,
        ).also {
            shadowOf(it).setCreatorPackage(pkg)
            shadowOf(it).setCreatorUid(Process.myUid())
        }
        val notification = Notification().apply {
            extras.putCharSequence(Notification.EXTRA_TEXT, text)
            extras.putCharSequence(Notification.EXTRA_TITLE, title)
            contentIntent = intent("open", PendingIntent.FLAG_IMMUTABLE)
            actions = arrayOf(Notification.Action.Builder(null, "返信", intent("reply", PendingIntent.FLAG_MUTABLE))
                .addRemoteInput(RemoteInput.Builder("message").build()).build())
        }
        return listener.addActiveNotification(StatusBarNotification(
            pkg, pkg, id, null, Process.myUid(), Process.myPid(), 0, notification, Process.myUserHandle(), time,
        ))
    }

    @Test fun learningRequiresSuccessfulCurrentExplicitOpenAndNeverStoresContent() {
        val prefs = app.getSharedPreferences("rinmado", 0)
        prefs.edit().putBoolean(NoticeLearning.ENABLED, true).commit()
        prefs.edit().also { NoticeLearning.reset(prefs, it) }.commit()
        val activity = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val key = post(90, "confidential learning body")
            val shown = NoticeListener.snapshot(app).single()
            assertFalse(prefs.contains(NoticeLearning.SCORE + pkg))
            assertFalse(openFromNotice(activity.get(), shown) { false })
            assertFalse(prefs.contains(NoticeLearning.SCORE + pkg))
            repeat(2) {
                assertTrue(openFromNotice(activity.get(), shown) { NoticeListener.open(activity.get(), shown) })
            }
            assertEquals(1_000, NoticeLearning.scores(prefs, listOf(shown))[pkg])
            service.cancelNotification(key)
            post(90, "replacement body")
            assertFalse(openFromNotice(activity.get(), shown) { error("stale notice must not launch") })
            assertEquals(1_000, NoticeLearning.scores(prefs, listOf(shown))[pkg])
            val persisted = prefs.all.filterKeys { it.startsWith(NoticeLearning.SCORE) }
            assertEquals(setOf(NoticeLearning.SCORE + pkg), persisted.keys)
            assertTrue(persisted.values.all { it is Long })
            assertFalse(persisted.toString().contains("body"))
            access(false)
            service.onListenerDisconnected()
            assertFalse(prefs.contains(NoticeLearning.SCORE + pkg))
        } finally {
            activity.pause().stop().destroy()
        }
    }

    @Test fun lockedOrNonInteractiveNeverReadsBodyEvenWhenLockOccursDuringLookup() {
        var reads = 0
        val probe = object : CharSequence by "本文" {
            override fun toString(): String { reads++; return "本文" }
        }
        post(1, probe)
        val ranks = Shadow.extract<Ranks>(service.currentRanking)
        val guard = shadowOf(app.getSystemService(KeyguardManager::class.java)!!)
        val power = shadowOf(app.getSystemService(PowerManager::class.java)!!)
        fun verify(block: (Boolean) -> Unit) {
            assertEquals("本文", NoticeListener.snapshot(app).single().fullText())
            assertTrue(reads > 0)
            reads = 0
            block(true)
            try {
                assertFalse(NoticeListener.ready(app))
                assertTrue(NoticeListener.snapshot(app).isEmpty())
                block(false)
                ranks.onLookup = { block(true) }
                assertTrue(NoticeListener.snapshot(app).isEmpty())
                assertFalse(NoticeListener.ready(app))
                assertEquals(0, reads)
            } finally {
                ranks.onLookup = {}
                block(false)
            }
        }
        verify { guard.setKeyguardLocked(it) }
        verify { guard.setIsDeviceLocked(it) }
        verify { power.setIsInteractive(!it) }
    }

    @Test fun titleTailIsVisibleOnlyInDetailAndParticipatesInRevalidation() {
        val prefix = "題".repeat(130)
        val key = post(1, "本文", title = prefix + "旧")
        val shown = NoticeListener.snapshot(app).single()
        assertEquals(NoticeListener.preview(prefix), shown.presentation().title)
        assertEquals(prefix + "旧", shown.presentation(detail = true).title)
        service.cancelNotification(key)
        assertEquals(key, post(1, "本文", title = prefix + "新"))
        assertEquals(0, NoticeListener.dismiss(app, listOf(shown)))
    }

    @Test fun changedBodyWithSameKeyAndTimeRejectsEveryAction() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val a = activity.get()
            val prefix = "あ".repeat(125)
            val key = post(1, prefix + "旧")
            val shown = NoticeListener.snapshot(app).single()
            service.cancelNotification(key)
            assertEquals(key, post(1, prefix + "新"))
            val current = NoticeListener.snapshot(app).single()
            assertEquals(shown.identity, current.identity)
            assertEquals(shown.text(), current.text())
            assertNotEquals(shown.fullText(), current.fullText())
            assertTrue(shown.canReply() && shown.canOpen() && shown.clearable())
            assertFalse(NoticeListener.reply(a, shown, "返信"))
            assertFalse(NoticeListener.snooze(a, shown, 1000))
            assertFalse(NoticeListener.open(a, shown))
            assertEquals(0, NoticeListener.dismiss(a, listOf(shown)))
            assertNull(shadowOf(a).nextStartedActivity)
            assertTrue(listener.snoozed.isEmpty())
            assertEquals(listOf(current), NoticeListener.snapshot(app))

            // Positive controls ensure the fake OS accepts each corresponding operation.
            assertTrue(NoticeListener.reply(a, current, "返信"))
            assertEquals("reply", shadowOf(a).nextStartedActivity.action)
            assertTrue(NoticeListener.open(a, current))
            assertEquals("open", shadowOf(a).nextStartedActivity.action)
            assertTrue(NoticeListener.snooze(a, current, 1000))
            assertEquals(listOf(key to 1000L), listener.snoozed)
            assertEquals(1, NoticeListener.dismiss(a, listOf(current)))
            assertTrue(NoticeListener.snapshot(app).isEmpty())
        } finally { activity.pause().stop().destroy() }
    }

    @Test fun homeSecuresOnGrantAndStaysSecureUntilDestroyedButShortcutDoesNot() {
        fun secure(a: Activity) = a.window.attributes.flags and FLAG_SECURE != 0
        access(false)
        val home = Robolectric.buildActivity(PaletteActivity::class.java).setup()
        try {
            assertFalse(secure(home.get()))
            access(true)
            NoticeListener.changed()
            assertTrue(secure(home.get()))
            access(false)
            NoticeListener.changed()
            assertTrue(secure(home.get()))
        } finally { home.pause().stop().destroy() }
        access(true)
        val shortcut = Robolectric.buildActivity(PaletteActivity.SearchShortcut::class.java).setup()
        try { assertFalse(secure(shortcut.get())) } finally { shortcut.pause().stop().destroy() }
    }

    @Test fun packageRemovalAndReinstallKeepExplicitRestrictions() {
        val home = Robolectric.buildActivity(PaletteActivity::class.java).create()
        try {
            val prefs = home.get().prefs
            val removed = "example.removed"
            val key = NoticeListener.LEVEL + removed
            for (level in 0..2) for (replacing in listOf(true, false)) {
                prefs.edit().putInt(NoticeListener.VERSION, 2).putBoolean(NoticeListener.AUTO, level != 2)
                    .putInt(key, level).putString("clockApp", "app:$removed/.Clock").apply()
                app.sendBroadcast(Intent(Intent.ACTION_PACKAGE_REMOVED, Uri.parse("package:$removed"))
                    .putExtra(Intent.EXTRA_REPLACING, replacing))
                shadowOf(Looper.getMainLooper()).idle()
                assertEquals(replacing, prefs.contains("clockApp"))
                assertEquals(replacing || level < 2, prefs.contains(key))
                NoticeListener.includeNew(prefs, setOf(removed))
                assertEquals(if (!replacing && level == 2) 0 else level, NoticeListener.level(prefs, removed))
            }
        } finally { home.destroy() }
    }

    private fun findText(decor: ViewGroup, label: String): SemanticsNode? {
        val root = decor.descendants.filterIsInstance<RootForTest>().first().semanticsOwner.rootSemanticsNode
        fun find(node: SemanticsNode): SemanticsNode? {
            if (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true) return node
            return node.children.firstNotNullOfOrNull(::find)
        }
        return find(root)
    }

    private fun scrollDialogTo(index: Int) {
        val decor = checkNotNull(ShadowDialog.getLatestDialog().window).decorView as ViewGroup
        val root = decor.descendants.filterIsInstance<RootForTest>().first().semanticsOwner.rootSemanticsNode
        fun scroll(node: SemanticsNode): Boolean {
            val action = node.config.getOrNull(SemanticsActions.ScrollToIndex)?.action
            return action?.invoke(index) ?: node.children.any(::scroll)
        }
        assertTrue(scroll(root))
    }

    private fun tapDialog(label: String) {
        val decor = checkNotNull(ShadowDialog.getLatestDialog().window).decorView as ViewGroup
        val node = checkNotNull(findText(decor, label)) { label }
        val action = generateSequence(node) { it.parent }
            .firstNotNullOf { it.config.getOrNull(SemanticsActions.OnClick)?.action }
        assertTrue(action())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun detailRequiresReselectionWhenKeyIsReposted() {
        val key = post(1, "更新前")
        val home = Robolectric.buildActivity(PaletteActivity::class.java).create().start().visible()
        val a = home.get()
        val decor = a.window.decorView as ViewGroup
        try {
            a.notices.resume(a)
            a.notices.select(a.notices.state.value.items.single().identity)
            a.setContent { RinmadoTheme(Appearance.Light, Palette.Paper) { NoticePage(a, {}, {}) } }
            shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS)
            assertNotNull(findText(decor, "更新前"))
            service.cancelNotification(key)
            post(1, "更新後", time = 2)
            NoticeListener.changed()
            shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS)
            assertNotNull(findText(decor, "ホームに戻る"))
            for (hidden in listOf("更新前", "更新後", "終了済み", "元アプリで開く", "この通知を消す")) {
                assertNull(hidden, findText(decor, hidden))
            }
        } finally {
            a.notices.pause()
            home.stop().destroy()
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun confirmClearAllSkipsLaterArrivalsAndRepostedKeys() {
        fun settle() = shadowOf(Looper.getMainLooper()).idleFor(600, TimeUnit.MILLISECONDS)
        post(1, "対象")
        val replaced = post(2, "更新前")
        val edited = post(4, "訂正前")
        val home = Robolectric.buildActivity(PaletteActivity::class.java).create().start().visible()
        val a = home.get()
        try {
            a.notices.resume(a)
            a.setContent { RinmadoTheme(Appearance.Light, Palette.Paper) { NoticeSheet(a, true, {}, {}) } }
            settle()
            // The clear button is the last LazyColumn row, below the three cards.
            scrollDialogTo(3)
            settle()
            tapDialog("すべて消去")
            settle()
            service.cancelNotification(replaced)
            post(2, "更新後", time = 2)
            post(3, "新着", time = 3)
            service.cancelNotification(edited)
            post(4, "訂正後")
            NoticeListener.changed()
            settle()
            tapDialog("消去")
            settle()
            assertEquals(listOf("新着", "更新後", "訂正後"), NoticeListener.snapshot(app).map { it.fullText() })
        } finally {
            a.notices.pause()
            home.stop().destroy()
        }
    }
}
