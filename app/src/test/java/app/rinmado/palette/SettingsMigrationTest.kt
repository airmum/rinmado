package app.rinmado.palette

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsMigrationTest {
    private val prefs get() = RuntimeEnvironment.getApplication().getSharedPreferences("test-settings", 0)

    @Test fun launcherIsListedAndSearchableWithoutRecommendingItself() {
        val app = RuntimeEnvironment.getApplication()
        AppCatalog.invalidate()
        try {
            val catalog = Catalog(app, prefs)
            val data = catalog.load()
            val own = data.all().single { it.icon()?.packageName == app.packageName }
            val title = if (app.packageName.endsWith(".trial")) "Rinmado 試用版" else "Rinmado"
            assertEquals(title, own.title())
            assertEquals("$title 通知プレビュー", app.getString(R.string.notice_listener_label))
            assertTrue(catalog.find("rinmado").contains(own))
            assertFalse(data.quick().contains(own))
        } finally {
            AppCatalog.invalidate()
        }
    }

    @Test fun launcherRecommendationFollowsSceneRulesAndSurvivesRestore() {
        val app = RuntimeEnvironment.getApplication()
        prefs.edit().clear().apply()
        val catalog = Catalog(app, prefs)
        val rules = catalog.habits
        val own = rules.launcherId
        val scene = catalog.load().scene()
        rules.rule(scene, "app:other/.Main", Personalization.HIDE)
        assertEquals(Personalization.HIDE, rules.ruleMode(scene, own))
        rules.rule(scene, own, Personalization.AUTOMATIC)
        assertTrue(Catalog(app, prefs).load().quick().any { it.id() == own })
        assertEquals(Personalization.AUTOMATIC, rules.ruleMode(scene, own))
        assertEquals(Personalization.HIDE, rules.ruleMode("other", own))
        val backup = SettingsBackup.encode(prefs.all)
        rules.rule(scene, own, Personalization.PIN)
        assertEquals(own, catalog.load().quick().first().id())
        rules.rule(scene, own, Personalization.HIDE)
        assertFalse(catalog.load().quick().any { it.id() == own })
        assertTrue(catalog.find("rinmado").any { it.id() == own })
        SettingsBackup.restore(prefs, SettingsBackup.decode(backup.inputStream()))
        assertTrue(catalog.load().quick().any { it.id() == own })
        assertTrue(rules.hidden(scene).contains("app:other/.Main"))
        rules.rule("other", own, Personalization.AUTOMATIC)
        rules.deleteScene("other")
        assertEquals(Personalization.HIDE, rules.ruleMode("other", own))
    }

    @Test fun migrateLegacyDisplayAndOrderingOnlyOnce() {
        for (hints in listOf(false, true)) for (icons in listOf(false, true)) {
            for (face in 0..4) for (wall in 0..5) for (mode in 0..4) {
                val values = mapOf("fnHints" to hints, "fnIcons" to icons, "face" to face,
                    "wall" to wall, "habitMode" to mode)
                val after = values + SettingsMigration.replacements(values)
                assertEquals(hints, after["fnHints"])
                assertEquals(if (face == 2) 0 else face, after["face"])
                assertEquals(if (wall == 3) 3 else 4, after["wall"])
                assertEquals(if (mode == 3) 2 else mode, after["habitMode"])
                assertTrue(SettingsMigration.replacements(after).isEmpty())
            }
        }
        prefs.edit().clear().putBoolean("fnIcons", true).putBoolean("fnHints", true).apply()
        SettingsMigration.upgrade(prefs)
        assertTrue(prefs.getBoolean("fnHints", false))
        prefs.edit().putInt("fnHints", 0).apply()
        SettingsMigration.upgrade(prefs)
        assertEquals(0, prefs.getInt("fnHints", -1))
    }

    @Test fun backupRoundTripDoesNotTransferHistoryOrHostState() {
        val keep = mapOf(
            "home.clearKeys" to true, "shortcut.clear" to false,
            "theme" to 1, "palette" to 4, "notice.level:com.example" to 2, "fn.C" to "camera", "sites" to "",
            "gesture.1.system" to true, "alias:app:a/b" to "時計", "pin:default" to setOf("app:a/b"),
            "scenes" to """[["s","朝",1,420,540]]""", "activeScene" to "auto",
            "scene.bt:s" to "Device", "scene.wifi:s" to "TestSSID"
        )
        val drop = mapOf("habitHistory" to "private", "usage:app:a/b" to 49, "board.owned" to setOf("12"),
            "folder" to "content://test", "fnIcons" to true, "notice.hiddenBody" to setOf("com.example"))
        val bytes = SettingsBackup.encode(keep + drop)
        val decoded = SettingsBackup.decode(bytes.inputStream())
        assertEquals(keep, decoded)
        prefs.edit().clear().putString("habitHistory", "local").putStringSet("board.owned", setOf("3")).apply()
        SettingsBackup.restore(prefs, decoded)
        assertEquals("local", prefs.getString("habitHistory", ""))
        assertEquals(setOf("3"), prefs.getStringSet("board.owned", null))
        assertTrue(prefs.getBoolean("notice.levelsMigrated", false))
        keep.forEach { (key, value) -> assertEquals(value, prefs.all[key]) }
    }

    @Test fun paletteRoundTripsWithoutReassigningSavedIds() {
        for (id in listOf(0, 1, 2, 4, 5, 6)) {
            val bytes = SettingsBackup.encode(mapOf("palette" to id))
            assertEquals(id, SettingsBackup.decode(bytes.inputStream())["palette"])
        }
        // ID 6 belongs to Instrument; the next unallocated and negative IDs remain invalid.
        for (id in listOf(7, -1)) {
            assertTrue(runCatching { SettingsBackup.encode(mapOf("palette" to id)) }.isFailure)
        }
    }

    @Test fun removedPaletteMigratesAndNewClockSurvivesRestartAndBackup() {
        prefs.edit().clear().putInt("palette", 3).putInt("face", ANALOG_HOME_FACE)
            .putBoolean(HOME_CALENDAR, true).putInt("notice.level:com.example", 0).commit()
        SettingsMigration.upgrade(prefs)
        SettingsMigration.upgrade(prefs)
        assertEquals(2, prefs.getInt("palette", -1))
        assertEquals(ANALOG_HOME_FACE, prefs.getInt("face", -1))
        assertTrue(prefs.getBoolean(HOME_CALENDAR, false))
        assertEquals(0, prefs.getInt("notice.level:com.example", -1))
        val legacy = """{"rinmado":1,"settings":{"palette":3,"face":2,"notice.level:com.example":0}}"""
        val decoded = SettingsBackup.decode(legacy.byteInputStream())
        assertEquals(mapOf("palette" to 2, "face" to 0, "notice.level:com.example" to 0), decoded)
        assertEquals(2, SettingsBackup.decode(SettingsBackup.encode(mapOf("palette" to 3)).inputStream())["palette"])
        assertEquals(ANALOG_HOME_FACE, SettingsBackup.decode(SettingsBackup.encode(prefs.all).inputStream())["face"])
    }

    @Test fun malformedImportsDoNotChangePreferences() {
        prefs.edit().clear().putInt("theme", 2).apply()
        listOf(
            """"theme":false""", """"fnHints":true""", """"habitHistory":"x"""",
            """"notice.level:com.example":3""", """"board.owned":["1"]""",
            """"suggestionColumns":0""", """"scenes":"[[]]"""", """"sites":"0,0""""
        ).forEach { field ->
            val invalid = """{"rinmado":1,"settings":{"palette":1,$field}}"""
            assertTrue(runCatching {
                SettingsBackup.restore(prefs, SettingsBackup.decode(invalid.byteInputStream()))
            }.isFailure)
            assertEquals(mapOf("theme" to 2), prefs.all)
        }
    }
}
