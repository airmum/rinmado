package app.rinmado.palette

import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsBackupTest {
    private val prefs get() = RuntimeEnvironment.getApplication().getSharedPreferences("backup-test", 0)

    private fun file(vararg fields: Pair<String, Any>): String {
        val settings = JSONObject().put("theme", 1).put("notice.level:example", 2)
        fields.forEach { (key, value) -> settings.put(key, value) }
        return JSONObject().put("rinmado", 1).put("settings", settings).toString()
    }

    private fun reject(input: String): String {
        prefs.edit().clear().putInt("theme", 2).putInt("notice.level:example", 0)
            .putString("activeScene", "local").putString("scenes", """[["local","夜",0,0,0]]""").apply()
        val before = prefs.all.toMap()
        val failure = assertThrows(SettingsBackup.InvalidSettings::class.java) {
            SettingsBackup.restore(prefs, SettingsBackup.decode(input.byteInputStream()))
        }
        assertEquals(before, prefs.all)
        return backupFailure(failure, writing = false)
    }

    @Test fun noticeLearningRemainsLocalAndRestoringARestrictionForgetsThatApp() {
        val packageName = "example"
        val score = NoticeLearning.SCORE + packageName
        prefs.edit().clear().putBoolean(NoticeLearning.ENABLED, true)
            .putString(score, "1:1").putInt("notice.level:$packageName", 2).apply()
        val portable = SettingsBackup.decode(SettingsBackup.encode(prefs.all).inputStream())
        assertFalse(portable.containsKey(NoticeLearning.ENABLED))
        assertFalse(portable.containsKey(score))
        SettingsBackup.restore(prefs, SettingsBackup.decode(file("notice.level:$packageName" to 0).byteInputStream()))
        assertFalse(prefs.contains(score))
        assertEquals(0, prefs.getInt("notice.level:$packageName", 2))
        assertTrue(prefs.getBoolean(NoticeLearning.ENABLED, false))
        reject(file(NoticeLearning.ENABLED to true))
        reject(file(score to "1:1"))
    }

    @Test fun iconCustomizationRoundTripsAndRejectsInvalidSourcesBeforeApplying() {
        val values = mapOf("iconColor" to 2, "iconShape" to 3, "iconPack" to "example.pack",
            "iconOverrides" to setOf("example.app/.Main=original", "another.app/.Main=example.pack:calendar"))
        assertEquals(values, SettingsBackup.decode(SettingsBackup.encode(values).inputStream()))
        reject(file("iconColor" to 3))
        reject(file("iconShape" to 4))
        reject(file("iconPack" to "example/pack"))
        reject(file("iconOverrides" to JSONArray(listOf("example.app/.Main=example.pack:../bad"))))
        reject(file("iconOverrides" to JSONArray(listOf("example.app/.Main=original", "example.app/.Main=example.pack:calendar"))))
    }

    @Test fun optionalSearchSourcesAndLibraryBadgesRoundTripWithoutPermissions() {
        val values = mapOf(SearchExpansion.SETTINGS to true, SearchExpansion.DORMANT to false,
            SearchExpansion.SHORTCUTS to true, "libraryBadges" to true, "contacts" to false,
            "folder" to "content://fixture/tree/private")
        val decoded = SettingsBackup.decode(SettingsBackup.encode(values).inputStream())
        assertFalse(decoded.containsKey("folder"))
        assertEquals(values - "folder", decoded)
        listOf(SearchExpansion.SETTINGS, SearchExpansion.DORMANT, SearchExpansion.SHORTCUTS, "libraryBadges")
            .forEach { reject(file(it to "true")) }
    }

    @Test fun sizeTypeAndLengthFailuresLeaveAllSettingsUntouched() {
        val raw = file("alias:x" to "短い")
        val limit = raw + " ".repeat(1_048_576 - raw.toByteArray().size)
        assertEquals("短い", SettingsBackup.decode(limit.byteInputStream())["alias:x"])
        assertTrue(reject(limit + " ").contains("1 MiB"))
        for (key in listOf("alias:x", "scene.bt:default", "scene.wifi:default", "webEngine", "sites", "activeScene")) {
            assertTrue(reject(file(key to "長".repeat(257))).contains("256"))
            reject(file(key to false))
        }
        for (key in listOf("fn.C", "clockApp", "gesture.4.app")) {
            assertTrue(reject(file(key to "a".repeat(1025))).contains("1024"))
            reject(file(key to 1))
        }
        for (key in listOf("pin:default", "hide:default")) {
            reject(file(key to "app"))
            reject(file(key to JSONArray().put(true)))
            reject(file(key to JSONArray().put("a".repeat(1025))))
            assertTrue(reject(file(key to JSONArray(List(501) { "same" }))).contains("500"))
        }
    }

    @Test fun validBoundariesAndOldWidgetModeRoundTrip() {
        val values = mapOf("alias:x" to "字".repeat(256), "clockApp" to "a".repeat(1024),
            "hide:default" to List(500) { "app:$it" }.toSet(), "pin:default" to setOf("b".repeat(1024)),
            "scenes" to """[["s","${"朝".repeat(24)}",3,0,1439]]""", "activeScene" to "s",
            "shortcut.clear" to true, "home.clearKeys" to true)
        val encoded = SettingsBackup.encode(values)
        assertEquals(values, SettingsBackup.decode(encoded.inputStream()))
        for (mode in listOf(-1, 0, 1, 2, 3, 4)) {
            val legacy = file("recommendedWidgetMode" to mode, "fnHints" to 2)
            val decoded = SettingsBackup.decode(legacy.byteInputStream())
            assertEquals(if (mode == 3) 2 else mode, decoded["recommendedWidgetMode"])
            assertFalse(decoded.containsKey("fnHints"))
        }
        reject(file("recommendedWidgetMode" to 5))
        reject(file("recommendedWidgetMode" to "3"))
    }

    @Test fun homeInstrumentsArePortableAndStrictlyValidated() {
        val values = mapOf("face" to ANALOG_HOME_FACE, HOME_CALENDAR to true)
        assertEquals(values, SettingsBackup.decode(SettingsBackup.encode(values).inputStream()))
        reject(file("face" to 5))
        assertEquals(0, SettingsBackup.decode(file("face" to 2).byteInputStream())["face"])
        reject(file(HOME_CALENDAR to 1))
    }

    @Test fun sceneReferencesAndRowsMustBeConsistentBeforeWriting() {
        for (key in listOf("activeScene", "scene.bt:missing", "scene.wifi:missing"))
            reject(file(key to "missing"))
        reject(file("pin:missing" to JSONArray()))
        reject(file("selfAuto:missing" to true))
        reject(file("scenes" to "[]", "activeScene" to "missing"))
        assertTrue(reject(file("scenes" to "[]")).contains("今の場面"))
        for (raw in listOf("""[["auto","朝",0,0,0]]""", """[["default","朝",0,0,0]]""",
                """[["s","朝",0,0,0],["s","夜",1,0,1]]""", """[["s","朝","1",2,3]]""",
                """[["s","朝",0,0,1440]]""", """[["s","${"朝".repeat(25)}",0,0,0]]""", "[]junk")) {
            reject(file("scenes" to raw, "activeScene" to "auto"))
        }
    }

    @Test fun replacingScenesLeavesDormantRulesLocalAndAllowsAnotherExport() {
        prefs.edit().clear().putString("scenes", """[["old","夜",0,0,0]]""")
            .putStringSet("hide:old", setOf("app:a")).putStringSet("hide:default", setOf("app:b")).apply()
        val replacement = file("scenes" to """[["new","朝",0,0,0]]""", "activeScene" to "new")
        SettingsBackup.restore(prefs, SettingsBackup.decode(replacement.byteInputStream()))
        val decoded = SettingsBackup.decode(SettingsBackup.encode(prefs.all).inputStream())
        assertEquals("new", decoded["activeScene"])
        assertEquals(setOf("app:b"), decoded["hide:default"])
        assertFalse(decoded.containsKey("hide:old"))
        assertEquals(setOf("app:a"), prefs.getStringSet("hide:old", null))
    }

    @Test fun legacySceneExportUsesACopyAndReportsValidationSeparatelyFromStorageErrors() {
        val raw = """[["s","朝","1","420","600"],["t","手動"]]"""
        prefs.edit().clear().putString("scenes", raw).apply()
        val decoded = SettingsBackup.decode(SettingsBackup.encode(prefs.all).inputStream())
        assertEquals("""[["s","朝",1,420,600],["t","手動",0,0,0]]""", decoded["scenes"])
        assertEquals(raw, prefs.getString("scenes", null))
        val error = assertThrows(SettingsBackup.InvalidSettings::class.java) {
            SettingsBackup.encode(mapOf("scenes" to """[["s","朝",0,"oops",0]]"""))
        }
        val explanation = backupFailure(error, writing = true)
        assertTrue(explanation.contains("設定の形式"))
        assertFalse(explanation.contains("空き容量"))
        assertTrue(backupFailure(IOException(), writing = true).contains("空き容量"))
        assertTrue(backupFailure(IOException(), writing = false).contains("アクセス"))
    }
}
