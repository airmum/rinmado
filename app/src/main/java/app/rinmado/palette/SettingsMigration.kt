package app.rinmado.palette

import android.content.SharedPreferences

internal object SettingsMigration {
    fun replacements(values: Map<String, *>): Map<String, Int> = buildMap {
        if (values["face"] == 2) put("face", 0)
        if (values["wall"] in setOf<Any?>(0, 1, 2, 5)) put("wall", 4)
        if (values["recommendedWidgetMode"] == 3) put("recommendedWidgetMode", 2)
        if (values["habitMode"] == 3) put("habitMode", 2)
    }

    @JvmStatic
    fun upgrade(prefs: SharedPreferences) {
        val updates = replacements(prefs.all)
        if (updates.isEmpty()) return
        val editor = prefs.edit()
        updates.forEach { (key, value) -> editor.putInt(key, value) }
        editor.apply()
    }
}
