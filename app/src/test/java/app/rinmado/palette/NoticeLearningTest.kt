package app.rinmado.palette

import app.rinmado.palette.NoticeListener.Item
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoticeLearningTest {
    private val prefs get() = RuntimeEnvironment.getApplication().getSharedPreferences("learning-test", 0)
    private val day = 20_000L
    private fun item(pkg: String, id: String = pkg, time: Long = 1) =
        Item(id, pkg, time, "private name", "private title", "private text", "private body", "", true, true, true)

    @Before fun reset() {
        prefs.edit().clear().commit()
        prefs.edit().also { NoticeLearning.reset(prefs, it) }.commit()
    }

    @Test fun decayExpirySaturationAndMalformedValues() {
        val value = NoticePriority.opened(0, day)
        assertEquals(1_000, NoticePriority.score(value, day))
        assertEquals(500, NoticePriority.score(value, day + 14))
        assertEquals(0, NoticePriority.score(value, day + 30))
        assertEquals(0, NoticePriority.score(value, day - 1))
        assertEquals(0, NoticePriority.score(-1, day))
        assertEquals(0, NoticePriority.score(day * 100_000 + 99_999, day))
        val saturated = (1..100).fold(0L) { old, _ -> NoticePriority.opened(old, day) }
        assertEquals(32_000, NoticePriority.score(saturated, day))
    }

    @Test fun coldStartAndMissingImportancePreserveOrderAndImportanceWins() {
        val newest = item("new")
        val frequent = item("frequent")
        val important = item("important")
        val items = listOf(newest, frequent, important)
        val ranks = mapOf("new" to 3, "frequent" to 3, "important" to 4)
        assertEquals(items, NoticePriority.order(items, ranks, emptyMap()))
        assertEquals(items, NoticePriority.order(items, emptyMap(), mapOf("frequent" to 5)))
        val ordered = NoticePriority.order(items, ranks, mapOf("frequent" to 5))
        assertEquals(listOf(important, frequent, newest), ordered)
        assertEquals(items.toSet(), ordered.toSet())
    }

    @Test fun disabledWritesNothingAndRepeatedNotificationCountsOnlyOnce() {
        val notice = item("chat")
        prefs.edit().putInt(NoticeListener.LEVEL + "chat", 2).commit()
        val before = prefs.all.toMap()
        NoticeLearning.record(prefs, notice, day)
        NoticeLearning.prune(prefs, day)
        assertEquals(before, prefs.all)
        prefs.edit().putBoolean(NoticeLearning.ENABLED, true).commit()
        repeat(3) { NoticeLearning.record(prefs, notice, day) }
        assertEquals(1_000, NoticeLearning.scores(prefs, listOf(notice), day)["chat"])
        NoticeLearning.record(prefs, item("chat", time = 2), day)
        assertEquals(2_000, NoticeLearning.scores(prefs, listOf(notice), day)["chat"])
        val stored = prefs.all.filterKeys { it.startsWith(NoticeLearning.SCORE) }
        assertEquals(setOf(NoticeLearning.SCORE + "chat"), stored.keys)
        assertTrue(stored.values.all { it is Long })
        assertFalse(stored.toString().contains("private"))
    }

    @Test fun boundsExpiryRestrictionResetAndRevocation() {
        prefs.edit().putBoolean(NoticeLearning.ENABLED, true).commit()
        repeat(205) { i ->
            prefs.edit().putInt(NoticeListener.LEVEL + "app$i", 2).commit()
            NoticeLearning.record(prefs, item("app$i"), day)
        }
        assertEquals(200, prefs.all.keys.count { it.startsWith(NoticeLearning.SCORE) })
        prefs.edit().putInt(NoticeListener.LEVEL + "app204", 0)
            .putString(NoticeLearning.SCORE + "corrupt", "private").commit()
        assertEquals(0, NoticeLearning.scores(prefs, listOf(item("corrupt")), day)["corrupt"])
        NoticeLearning.prune(prefs, day)
        assertFalse(prefs.contains(NoticeLearning.SCORE + "app204"))
        assertFalse(prefs.contains(NoticeLearning.SCORE + "corrupt"))
        NoticeLearning.prune(prefs, day + 30)
        assertFalse(prefs.all.keys.any { it.startsWith(NoticeLearning.SCORE) })
        NoticeLearning.record(prefs, item("app203", time = 2), day + 30)
        NoticeLearning.revoked(prefs)
        assertFalse(prefs.all.keys.any { it.startsWith(NoticeLearning.SCORE) })
        assertEquals(0, NoticeListener.level(prefs, "app204"))
        // Reset also forgets in-memory duplicate tokens without changing the enabled switch.
        prefs.edit().also { NoticeLearning.reset(prefs, it) }.commit()
        NoticeLearning.record(prefs, item("app203", time = 2), day + 30)
        assertEquals(1_000, NoticeLearning.scores(prefs, listOf(item("app203")), day + 30)["app203"])
        assertTrue(prefs.getBoolean(NoticeLearning.ENABLED, false))
    }
}
