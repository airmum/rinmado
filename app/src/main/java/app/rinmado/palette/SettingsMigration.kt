package app.rinmado.palette

import androidx.core.content.edit

import android.content.SharedPreferences
import app.rinmado.palette.ui.theme.Palette

internal object SettingsMigration {
    fun replacements(values: Map<String, *>): Map<String, Int> = buildMap {
        if (values["face"] == 2) put("face", 0)
        if (values["palette"] == 3) put("palette", Palette.Paper.pref)
        if (values["wall"] in setOf<Any?>(0, 1, 2, 5)) put("wall", 4)
        if (values["recommendedWidgetMode"] == 3) put("recommendedWidgetMode", 2)
        if (values["habitMode"] == 3) put("habitMode", 2)
    }

    @JvmStatic
    fun upgrade(prefs: SharedPreferences) {
        val updates = replacements(prefs.all)
        if (updates.isEmpty()) return
        prefs.edit { updates.forEach { (key, value) -> putInt(key, value) } }
    }
}
