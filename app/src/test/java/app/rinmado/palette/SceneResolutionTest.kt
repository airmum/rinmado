package app.rinmado.palette

import android.content.Context
import android.content.SharedPreferences
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SceneResolutionTest {
    private val now = ZonedDateTime.parse("2026-12-22T08:30:00+09:00")
    private val car = Habits.Scene("car", "車", 0, 0, 0)
    private val home = Habits.Scene("home", "家", 0, 0, 0)
    private val morning = Habits.Scene("am", "朝", 1, 420, 540)
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private fun prefs(): SharedPreferences = context.getSharedPreferences("scene-test", Context.MODE_PRIVATE)
    private fun names(vararg values: String) = ConnectedNames(values.toSet(), true)

    @Test fun unavailableIsNotDisconnectedOrAnOrdinarySceneLaunch() {
        val p = prefs()
        p.edit().putString("scene.bt:car", "Car").putString("scene.wifi:home", "Home").apply()
        val scenes = listOf(car, home, morning)
        val uncertain = HabitSettings.resolve(scenes, p, now, ConnectionSnapshot.Unknown)
        assertEquals(Habits.DEFAULT_SCENE, uncertain.scene())
        assertFalse(uncertain.confirmed())
        assertEquals("", uncertain.learningScene())
        assertEquals("接続未確認", uncertain.reason())

        val disconnected = HabitSettings.resolve(scenes, p, now, ConnectionSnapshot(names(), names()))
        assertEquals(morning, disconnected.scene())
        assertEquals("時間帯", disconnected.reason())
        assertEquals("am", disconnected.learningScene())
    }

    @Test fun higherPriorityUnknownDoesNotClassifyALowerPriorityMatch() {
        val p = prefs()
        p.edit().putString("scene.bt:car", "Car").putString("scene.wifi:home", "Home").apply()
        val scenes = listOf(car, home, morning)
        val snapshot = ConnectionSnapshot(wifi = names("Home"))
        assertFalse(HabitSettings.resolve(scenes, p, now, snapshot).confirmed())
        val connected = HabitSettings.resolve(scenes, p, now, snapshot.copy(bluetooth = names()))
        assertEquals(home, connected.scene())
        assertEquals("Wi-Fi", connected.reason())
        assertEquals("home", connected.learningScene())
    }

    @Test fun eitherVerifiedConditionIsSufficientAndManualOverridesUnknown() {
        val p = prefs()
        p.edit().putString("scene.bt:car", "Car").putString("scene.wifi:car", "Garage").apply()
        val scenes = listOf(car, home, morning)
        val partial = ConnectionSnapshot(bluetooth = ConnectedNames(setOf("Car"), false))
        assertEquals(car, HabitSettings.resolve(scenes, p, now, partial).scene())
        assertEquals("Bluetooth", HabitSettings.resolve(scenes, p, now, partial).reason())
        val wifi = HabitSettings.resolve(scenes, p, now, ConnectionSnapshot(wifi = names("Garage")))
        assertTrue(wifi.confirmed())
        assertEquals(car, wifi.scene())

        p.edit().putString("activeScene", "home").apply()
        val manual = HabitSettings.resolve(scenes, p, now, ConnectionSnapshot.Unknown)
        assertEquals(home, manual.scene())
        assertEquals("home", manual.learningScene())
        assertEquals("手動", manual.reason())
    }

    @Test fun foregroundOwnersShareOneReceiverAndTheLastOwnerReleasesIt() {
        val app = RuntimeEnvironment.getApplication()
        val p = app.getSharedPreferences("rinmado", Context.MODE_PRIVATE)
        Personalization(app, p).writeScenes(listOf(home))
        p.edit().putString("scene.wifi:home", "Home").apply()
        val shadow = org.robolectric.Shadows.shadowOf(app)
        shadow.grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        fun receivers() = shadow.registeredReceivers.count {
            it.intentFilter.hasAction(android.net.wifi.WifiManager.NETWORK_STATE_CHANGED_ACTION)
        }
        val before = receivers()
        val stopHome = SceneConnections.observe(app) {}
        try {
            assertEquals(before + 1, receivers())
            val stopShortcut = SceneConnections.observe(app) {}
            try {
                assertEquals(before + 1, receivers())
                stopHome()
                assertEquals(before + 1, receivers())
            } finally { stopShortcut() }
            assertEquals(before, receivers())
            assertEquals(ConnectionSnapshot.Unknown, SceneConnections.current(app))
        } finally { stopHome() }
    }

    @Test fun singleWidgetReadWithNoConditionsLeavesNoForegroundState() {
        val p = prefs()
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        try {
            val result = executor.submit<ConnectionSnapshot> { SceneConnections.forWidget(context, p) }
                .get(2, java.util.concurrent.TimeUnit.SECONDS)
            assertEquals(ConnectionSnapshot.Unknown, result)
            assertEquals(ConnectionSnapshot.Unknown, SceneConnections.current(context))
        } finally { executor.shutdownNow() }
    }

    @Test fun widgetReadsCurrentWifiEvenWithoutAnyForegroundOwner() {
        val app = RuntimeEnvironment.getApplication()
        val p = prefs()
        Personalization(app, p).writeScenes(listOf(home, morning))
        p.edit().putString("scene.wifi:home", "Home").apply()
        val shadow = org.robolectric.Shadows.shadowOf(app)
        shadow.grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        val manager = app.getSystemService(android.net.wifi.WifiManager::class.java)
        val wifi = org.robolectric.shadows.ShadowWifiInfo.newInstance()
        org.robolectric.Shadows.shadowOf(wifi).apply {
            setSSID("Home")
            setSupplicantState(android.net.wifi.SupplicantState.COMPLETED)
        }
        org.robolectric.Shadows.shadowOf(manager).apply {
            setWifiState(android.net.wifi.WifiManager.WIFI_STATE_ENABLED)
            setConnectionInfo(wifi)
        }
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        fun sample() = executor.submit<ConnectionSnapshot> { SceneConnections.forWidget(app, p) }
            .get(2, java.util.concurrent.TimeUnit.SECONDS)
        try {
            val connected = HabitSettings.resolve(listOf(home, morning), p, now, sample())
            assertEquals(home, connected.scene())
            org.robolectric.Shadows.shadowOf(wifi).setSSID(android.net.wifi.WifiManager.UNKNOWN_SSID)
            assertFalse(HabitSettings.resolve(listOf(home, morning), p, now, sample()).confirmed())
            org.robolectric.Shadows.shadowOf(manager).setWifiState(android.net.wifi.WifiManager.WIFI_STATE_DISABLED)
            assertEquals(morning, HabitSettings.resolve(listOf(home, morning), p, now, sample()).scene())
            shadow.denyPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
            assertFalse(HabitSettings.resolve(listOf(home, morning), p, now, sample()).confirmed())
            assertEquals(ConnectionSnapshot.Unknown, SceneConnections.current(app))
        } finally { executor.shutdownNow() }
    }

    @Test fun coldWidgetLaunchCannotLearnAConnectionSceneFromMissingState() {
        val p = prefs()
        p.edit().putString("scene.wifi:home", "Home").apply()
        val habits = Personalization(context, p)
        habits.writeScenes(listOf(home, morning))
        val choice = HabitSettings.resolve(habits, p, now)
        assertEquals("", choice.learningScene())
        assertFalse(choice.confirmed())
        val time = System.currentTimeMillis()
        val stored = habits.record("app:test", "test", time, choice.learningScene(), "ka")
        assertEquals("", stored.last().scene())
        assertEquals("ka", stored.last().shortQuery())
        assertEquals(1, p.getInt("usage:app:test", 0))
    }
}
