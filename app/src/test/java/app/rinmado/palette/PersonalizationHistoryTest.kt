package app.rinmado.palette

import android.content.Context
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
class PersonalizationHistoryTest {
    @Test fun earlierUnclassifiedLaunchAndLaterConfirmedLaunchBothSurvive() {
        val app = RuntimeEnvironment.getApplication()
        val p = app.getSharedPreferences("unknown-history", Context.MODE_PRIVATE)
        val habits = Personalization(app, p)
        val now = System.currentTimeMillis()
        habits.record("app:example/.Main", "example", now - 3_000, "", "ka")
        habits.record("app:example/.Main", "example", now, "home", "ke")
        val history = habits.localHistory(now)
        assertEquals(listOf("", "home"), history.map { it.scene() })
        assertEquals(listOf("ka", "ke"), history.map { it.shortQuery() })
    }

    @Test fun writesAndForgettingAreOrderedAcrossOwners() {
        val app = RuntimeEnvironment.getApplication()
        val p = app.getSharedPreferences("history-queue", Context.MODE_PRIVATE)
        val one = Personalization(app, p)
        val two = Personalization(app, p)
        val now = System.currentTimeMillis()
        val done = java.util.concurrent.CountDownLatch(1)
        val id = "app:example/.Main"
        one.recordLater(id, "example", now - 100, "old", "ka") {}
        two.forgetLater("example") { check(it) }
        one.recordLater(id, "example", now, "new", "ke") { done.countDown() }
        assertTrue(done.await(3, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals(listOf("new"), two.localHistory(now).map { it.scene() })
        assertEquals(1, p.getInt("usage:$id", 0))
    }

    @Test fun longQueriesRetainOnlyPrefixAndLegacyDirectSelectionIsPreserved() {
        val app = RuntimeEnvironment.getApplication()
        val p = app.getSharedPreferences("prefix-history-test", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        p.edit().putString("habitHistory", org.json.JSONArray().put(org.json.JSONArray()
            .put("old").put(now - 2000).put("default").put("app:old").put("phot")).toString()).apply()
        val first = Personalization(app, p)
        first.record("app:new", "new", now, "default", "photomemo")
        val read = Personalization(app, p).localHistory(now)
        assertEquals(listOf("phot", "phot"), read.map { it.shortQuery() })
        assertEquals(listOf(false, true), read.map { it.prefixOnly() })
        assertFalse(p.getString("habitHistory", "").orEmpty().contains("photomemo"))
        first.resetPackage("new")
        assertEquals(listOf(false), Personalization(app, p).localHistory(now).map { it.prefixOnly() })
    }

    @Test fun forgetPackageRemovesOnlyThatPackagesLearningAcrossComponentsAndReaders() {
        val app = RuntimeEnvironment.getApplication()
        val p = app.getSharedPreferences("history-test", Context.MODE_PRIVATE)
        val first = Personalization(app, p)
        val second = Personalization(app, p)
        val now = System.currentTimeMillis()
        val one = "app:com.example/.Main"
        val two = "app:com.example/.Other"
        val neighbor = "app:com.example.more/.Main"
        first.record(one, "com.example", now, "work", "ka")
        first.record(two, "com.example", now, "default", "")
        first.record(neighbor, "com.example.more", now, "work", "ka")
        p.edit().putString("alias:$one", "別名").putStringSet("pin:default", setOf(one))
            .putStringSet("hide:work", setOf(two)).putInt("notice.level:com.example", 1).apply()
        assertEquals(3, second.localHistory(now).size)
        first.resetPackage("com.example")
        assertEquals(listOf("com.example.more"), second.localHistory(now).map { it.packageName() })
        assertFalse(p.contains("usage:$one"))
        assertFalse(p.contains("usage:$two"))
        assertEquals(1, p.getInt("usage:$neighbor", 0))
        assertEquals("別名", p.getString("alias:$one", null))
        assertTrue(one in first.pinned("default"))
        assertTrue(two in first.hidden("work"))
        assertEquals(1, p.getInt("notice.level:com.example", -1))
        second.record(one, "com.example", now, "default", "")
        assertEquals(1, p.getInt("usage:$one", 0))
    }
}
