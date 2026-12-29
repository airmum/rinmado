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
