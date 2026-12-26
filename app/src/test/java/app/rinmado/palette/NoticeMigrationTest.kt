package app.rinmado.palette

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoticeMigrationTest {
    private val prefs get() = RuntimeEnvironment.getApplication().getSharedPreferences("notice-test", 0)

    @Test fun stripCutoffPreservesEmojiSequence() {
        val sample = "あ".repeat(119) + "👩‍💻"
        assertEquals(sample, NoticeListener.preview(sample))
        assertEquals(sample + "…", NoticeListener.preview(sample + "続き"))
    }

    @Test fun oldModesAndListsAreReadOnce() {
        for (mode in 0..2) {
            prefs.edit().clear().putStringSet("notice.apps", setOf("hidden", "selected", "other"))
                .putStringSet("notice.hiddenBody", setOf("hidden"))
                .putStringSet("notice.text", setOf("hidden", "selected", "excluded"))
                .putInt("notice.bodyMode", mode).putBoolean("notice.enabled", false).apply()
            val packages = setOf("excluded", "hidden", "selected", "other")
            NoticeListener.includeNew(prefs, packages)
            val expected = listOf(0, 1, 2, 2)
            assertEquals(expected, packages.map { NoticeListener.level(prefs, it) })
            prefs.edit().putInt("notice.level:selected", 0).apply()
            NoticeListener.includeNew(prefs, packages + "new")
            assertEquals(0, NoticeListener.level(prefs, "selected"))
            assertEquals(2, NoticeListener.level(prefs, "new"))
        }
    }

    @Test fun v2UpgradesOnceWithAndWithoutLegacyHiddenList() {
        for (hidden in listOf(false, true)) {
            val edit = prefs.edit().clear().putBoolean("notice.levelsMigrated", true)
                .putInt("notice.level:a", 1).putInt("notice.level:b", 1).putInt("notice.level:c", 0)
                .putInt("notice.level:d", 2)
            if (hidden) edit.putStringSet("notice.hiddenBody", setOf("b"))
            edit.apply()
            NoticeListener.includeNew(prefs, setOf("a", "b", "c", "d"))
            assertEquals(listOf(2, if (hidden) 1 else 2, 0, 2),
                listOf("a", "b", "c", "d").map { NoticeListener.level(prefs, it) })
            prefs.edit().putInt("notice.level:a", 1).apply()
            NoticeListener.includeNew(prefs, setOf("a", "b", "c", "d", "e"))
            assertEquals(1, NoticeListener.level(prefs, "a"))
            assertEquals(2, NoticeListener.level(prefs, "e"))
        }
    }

    @Test fun bodySwitchDoesNotRewritePerAppDecisions() {
        prefs.edit().clear().apply()
        val pkgs = setOf("normal", "name", "off")
        NoticeListener.includeNew(prefs, pkgs)
        prefs.edit().putInt("notice.level:name", 1).putInt("notice.level:off", 0).apply()
        fun levels() = pkgs.map { NoticeListener.displayLevel(prefs, it) }
        assertEquals(listOf(2, 1, 0), levels())
        prefs.edit().putBoolean(NoticeListener.BODY, false).apply()
        assertEquals(listOf(1, 1, 0), levels())
        assertEquals(2, NoticeListener.level(prefs, "normal"))
        prefs.edit().putBoolean(NoticeListener.BODY, true).apply()
        assertEquals(listOf(2, 1, 0), levels())
    }

    @Test fun installDefaultsAreAppliedOnlyOnce() {
        prefs.edit().clear().apply()
        assertFalse(NoticeListener.includeNew(prefs, emptySet()))
        NoticeListener.includeNew(prefs, setOf("first"))
        prefs.edit().putBoolean("notice.auto", false).apply()
        NoticeListener.includeNew(prefs, setOf("first", "second"))
        assertEquals(2, NoticeListener.level(prefs, "first"))
        assertEquals(0, NoticeListener.level(prefs, "second"))
        assertEquals(0, NoticeListener.level(prefs, "unknown"))
        assertFalse(prefs.contains("notice.bodyMode"))
        assertFalse(prefs.contains("notice.apps"))
    }
}
