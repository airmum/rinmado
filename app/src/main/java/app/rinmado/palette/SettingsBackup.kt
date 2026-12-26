package app.rinmado.palette

import android.content.SharedPreferences
import app.rinmado.palette.ui.theme.Palette
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.InputStream

/** Only portable settings cross the SAF boundary. Never transfer URI grants, widget IDs or history. */
internal object SettingsBackup {
    private const val MAX_BYTES = 1_048_576
    private val switches = setOf("one.clockLow", "statusBarVisible", "pair", "boardLeft", "keyHaptics",
        "shortcutABC", "notice.enabled", "notice.showDuringMute", "notice.auto", "notice.showBody", "home.showScene", "notice.autoAdvance",
        "suggestionNames", "suggestionBadges", "rememberLaunches", "events", "contacts",
        "one.homeExternalWidgets", "recommendedWidgetLabels", "recommendedWidgetCompact",
        "recommendedWidgetBackground")
    private val ranges: Map<String, Iterable<Int>> = mapOf(
        "theme" to 0..2, "palette" to Palette.entries.map { it.pref }, "keyFeel" to 0..2, "wall" to 3..4, "face" to listOf(0, 1, 3),
        "innerLibrary" to 0..2, "outerLibrary" to 0..2, "innerDensity" to 0..2, "outerDensity" to 0..2,
        "innerColumns" to 0..10, "outerColumns" to 0..10, "home.abcSize.v2" to listOf(48, 56),
        "suggestionCount" to 0..24, "suggestionColumns" to 3..6,
        "habitMode" to listOf(0, 1, 2, 4), "recommendedWidgetShape" to 0..2,
        "recommendedWidgetMode" to -1..4
    )
    private val gestures = Regex("gesture\\.[0-4]")
    private val strings = Regex("fn\\.[A-Z]|gesture\\.[0-4]\\.app|(?:alias|scene\\.bt|scene\\.wifi):.+")
    private val stringSets = Regex("(?:pin|hide):.+")
    private val selfAuto = Regex("selfAuto:.+")
    private val levels = Regex("notice\\.level:[A-Za-z0-9_.]+")
    private fun portable(key: String): Boolean = key in switches || selfAuto.matches(key) || key in ranges ||
        gestures.matches(key) || key.endsWith(".system") && gestures.matches(key.removeSuffix(".system")) ||
        key in listOf("clockApp", "activeScene", "scenes", "sites", "webEngine") ||
        strings.matches(key) || stringSets.matches(key) || levels.matches(key)

    private fun validateScenes(raw: String) {
        val scenes = JSONArray(raw)
        val ids = mutableSetOf("auto", "default")
        for (i in 0 until scenes.length()) {
            val row = scenes.getJSONArray(i)
            require(row.length() == 5 && row[0] is String && row[1] is String)
            require(row.getString(0).isNotBlank() && ids.add(row.getString(0)))
            require(row.getString(1).isNotBlank() && row.getString(1).length <= 24)
            require(row[2] as Int in 0..3 && row[3] as Int in 0..1439 && row[4] as Int in 0..1439)
        }
    }

    private fun validated(key: String, value: Any): Any {
        require(key.length <= 1024 && portable(key))
        when {
            key in switches || selfAuto.matches(key) || key.endsWith(".system") && gestures.matches(key.removeSuffix(".system")) ->
                require(value is Boolean)
            key in ranges -> require(value is Int && value in ranges.getValue(key))
            levels.matches(key) -> require(value is Int && value in 0..2)
            gestures.matches(key) -> require(value is Int && value in 0..12)
            stringSets.matches(key) -> {
                require(value is JSONArray)
                return (0 until value.length()).map { value[it] as String }.toSet()
            }
            else -> {
                require(value is String)
                if (key == "scenes") validateScenes(value)
                if (key == "sites" && value.isNotEmpty()) {
                    val ids = value.split(",").map(String::toInt)
                    require(ids.distinct() == ids && ids.all { it in Destinations.all.indices })
                }
            }
        }
        return value
    }

    fun encode(values: Map<String, *>): ByteArray {
        val data = JSONObject()
        values.filterKeys(::portable).forEach { (key, value) ->
            data.put(key, if (value is Set<*>) JSONArray(value.toList()) else value)
        }
        val bytes = JSONObject().put("rinmado", 1).put("settings", data).toString().toByteArray()
        decode(bytes.inputStream())
        return bytes
    }

    fun decode(input: InputStream): Map<String, Any> {
        val bytes = input.readNBytes(MAX_BYTES + 1)
        require(bytes.size <= MAX_BYTES)
        val parser = JSONTokener(bytes.decodeToString(throwOnInvalidSequence = true))
        val root = parser.nextValue() as JSONObject
        require(parser.nextClean() == '\u0000' && root["rinmado"] == 1)
        val settings = root.getJSONObject("settings")
        require(settings.length() > 0)
        // Accept a valid Step 2 export, but never import its retired option.
        if (settings.has("fnHints")) {
            require(settings["fnHints"] is Int && settings.getInt("fnHints") in 0..2)
            settings.remove("fnHints")
            require(settings.length() > 0)
        }
        return settings.keys().asSequence().associateWith { validated(it, settings[it]) }
    }

    fun restore(prefs: SharedPreferences, values: Map<String, Any>) {
        val editor = prefs.edit()
        for ((key, value) in values) {
            when (value) {
                is Int -> editor.putInt(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is String -> editor.putString(key, value)
                is Set<*> -> editor.putStringSet(key, value.map { it as String }.toSet())
                else -> error("Unsupported setting")
            }
        }
        if (values.keys.any(levels::matches)) editor.putBoolean("notice.levelsMigrated", true).putInt(NoticeListener.VERSION, 2)
        editor.apply()
    }
}
