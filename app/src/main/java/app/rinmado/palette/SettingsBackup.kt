package app.rinmado.palette

import androidx.core.content.edit

import android.content.SharedPreferences
import app.rinmado.palette.ui.theme.Palette
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.InputStream

/** Only portable settings cross the SAF boundary. Never transfer URI grants, widget IDs or history. */
internal object SettingsBackup {
    private const val MAX_BYTES = 1_048_576
    private const val MAX_TEXT = 256
    // App IDs contain both a package and a class name, also used in alias keys.
    private const val MAX_ID = 1024
    private const val MAX_ITEMS = 500
    class InvalidSettings(message: String) : IllegalArgumentException(message)

    private inline fun <T> validate(block: () -> T): T = try {
        block()
    } catch (e: InvalidSettings) {
        throw e
    } catch (_: Exception) {
        throw InvalidSettings("設定の形式、型、または値が正しくありません。")
    } catch (_: StackOverflowError) {
        throw InvalidSettings("設定の構造が複雑すぎます。")
    }

    private fun checkedString(value: Any, limit: Int = MAX_TEXT): String {
        require(value is String)
        if (value.length > limit) throw InvalidSettings("設定に${limit}文字を超える項目があります。")
        return value
    }
    private val switches = setOf("one.clockLow", HOME_CALENDAR, "statusBarVisible", "pair", "boardLeft", "keyHaptics",
        "home.clearKeys", "shortcut.clear", "shortcutABC", "notice.enabled", "notice.showDuringMute", "notice.auto", "notice.showBody", "home.showScene", "notice.autoAdvance",
        "suggestionNames", "suggestionBadges", "libraryBadges", "rememberLaunches", "events", "contacts",
        SearchExpansion.SETTINGS, SearchExpansion.DORMANT, SearchExpansion.SHORTCUTS,
        "one.homeExternalWidgets", "recommendedWidgetLabels", "recommendedWidgetCompact",
        "recommendedWidgetBackground")
    private val ranges: Map<String, Iterable<Int>> = mapOf(
        "theme" to 0..2, "palette" to Palette.entries.map { it.pref }, "keyFeel" to 0..2, "wall" to 3..4, "face" to listOf(0, 1, ANALOG_HOME_FACE, 3),
        "innerLibrary" to 0..2, "outerLibrary" to 0..2, "innerDensity" to 0..2, "outerDensity" to 0..2,
        "innerColumns" to 0..10, "outerColumns" to 0..10, "home.abcSize.v2" to listOf(48, 56),
        "suggestionCount" to 0..24, "suggestionColumns" to 3..6,
        "habitMode" to listOf(0, 1, 2, 4), "recommendedWidgetShape" to 0..2,
        "recommendedWidgetMode" to listOf(-1, 0, 1, 2, 4), "iconColor" to 0..2, "iconShape" to 0..3
    )
    private val gestures = Regex("gesture\\.[0-4]")
    private val strings = Regex("fn\\.[A-Z]|gesture\\.[0-4]\\.app|(?:alias|scene\\.bt|scene\\.wifi):.+")
    private val stringSets = Regex("(?:pin|hide):.+")
    private val selfAuto = Regex("selfAuto:.+")
    private val levels = Regex("notice\\.level:[A-Za-z0-9_.]+")
    private fun portable(key: String): Boolean = key in switches || selfAuto.matches(key) || key in ranges ||
        gestures.matches(key) || key.endsWith(".system") && gestures.matches(key.removeSuffix(".system")) ||
        key in listOf("clockApp", "activeScene", "scenes", "sites", "webEngine", "iconPack", "iconOverrides") ||
        strings.matches(key) || stringSets.matches(key) || levels.matches(key)

    private fun sceneRows(raw: String): JSONArray {
        val parser = JSONTokener(raw)
        val scenes = parser.nextValue() as JSONArray
        require(parser.nextClean() == '\u0000')
        if (scenes.length() > MAX_ITEMS) throw InvalidSettings("場面が${MAX_ITEMS}件を超えています。")
        return scenes
    }

    // Only local legacy preferences may omit numeric fields or store them as text.
    // Canonicalize a copy for export, never coerce untrusted imports.
    private fun exportScenes(raw: String): String {
        val scenes = sceneRows(raw)
        for (i in 0 until scenes.length()) {
            val row = scenes.getJSONArray(i)
            require(row.length() in 2..5)
            for (field in 2..4) {
                if (field >= row.length()) row.put(0)
                else if (row[field] is String) row.put(field, row.getString(field).toInt())
            }
        }
        return scenes.toString()
    }

    private fun sceneIds(raw: String): Set<String> {
        val scenes = sceneRows(raw)
        val ids = mutableSetOf("default")
        for (i in 0 until scenes.length()) {
            val row = scenes.getJSONArray(i)
            require(row.length() == 5)
            val id = checkedString(row[0])
            require(id.isNotBlank() && id != "auto" && ids.add(id))
            require(checkedString(row[1], 24).isNotBlank())
            require(row[2] as Int in 0..3 && row[3] as Int in 0..1439 && row[4] as Int in 0..1439)
        }
        return ids
    }

    private fun migratedPortableValue(key: String, value: Any?): Any? = when (key) {
        "recommendedWidgetMode", "palette", "face" ->
            SettingsMigration.replacements(mapOf(key to value))[key] ?: value
        else -> value
    }

    private fun validated(key: String, value: Any): Any {
        require(key.length <= MAX_ID && portable(key))
        when {
            key in switches || selfAuto.matches(key) || key.endsWith(".system") && gestures.matches(key.removeSuffix(".system")) ->
                require(value is Boolean)
            key in ranges -> {
                require(value is Int)
                val current = migratedPortableValue(key, value) as Int
                require(current in ranges.getValue(key))
                return current
            }
            levels.matches(key) -> require(value is Int && value in 0..2)
            gestures.matches(key) -> require(value is Int && value in 0..12)
            key == "iconPack" -> return IconStyle.checkedPack(value)
            key == "iconOverrides" -> return IconStyle.checkedOverrides(value)
            stringSets.matches(key) -> {
                require(value is JSONArray)
                if (value.length() > MAX_ITEMS) throw InvalidSettings("固定または除外が1場面で${MAX_ITEMS}件を超えています。")
                return (0 until value.length()).mapTo(mutableSetOf()) { checkedString(value[it], MAX_ID) }
            }
            else -> {
                require(value is String)
                if (key != "scenes") {
                    val appId = key == "clockApp" || key.startsWith("fn.") || key.endsWith(".app") && key.startsWith("gesture.")
                    checkedString(value, if (appId) MAX_ID else MAX_TEXT)
                }
                if (key == "sites" && value.isNotEmpty()) {
                    val ids = value.split(",").map(String::toInt)
                    require(ids.distinct() == ids && ids.all { it in Destinations.all.indices })
                }
            }
        }
        return value
    }

    private fun orphaned(key: String, ids: Set<String>): Boolean =
        (stringSets.matches(key) || selfAuto.matches(key) || key.startsWith("scene.")) &&
            key.substringAfter(':') !in ids

    fun encode(values: Map<String, *>): ByteArray = validate {
        val data = JSONObject()
        val scenes = values["scenes"]?.let { exportScenes(it as String) }
        val ids = sceneIds(scenes ?: "[]")
        values.filterKeys(::portable).forEach { (key, value) ->
            // Merging a different scene list can leave dormant local rules behind.
            if (orphaned(key, ids)) return@forEach
            val portableValue = when {
                value is Set<*> -> JSONArray(value.toList())
                key == "scenes" -> scenes
                else -> migratedPortableValue(key, value)
            }
            data.put(key, portableValue)
        }
        val bytes = JSONObject().put("rinmado", 1).put("settings", data).toString().toByteArray()
        decode(bytes.inputStream())
        bytes
    }

    fun decode(input: InputStream): Map<String, Any> {
        val bytes = input.readNBytes(MAX_BYTES + 1)
        if (bytes.size > MAX_BYTES) throw InvalidSettings("設定ファイルが1 MiBを超えています。")
        return validate { parse(bytes) }
    }

    private fun parse(bytes: ByteArray): Map<String, Any> {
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
        val values = settings.keys().asSequence().associateWith { validated(it, settings[it]) }
        val ids = sceneIds(values["scenes"] as? String ?: "[]")
        val selected = values["activeScene"] as? String ?: "auto"
        if (selected != "auto" && selected !in ids)
            throw InvalidSettings("選択された場面が設定ファイルにありません。")
        if (values.keys.any { orphaned(it, ids) })
            throw InvalidSettings("設定ファイルにない場面を参照しています。")
        return values
    }

    private fun imported(values: Map<String, Any>): Map<String, Any> =
        if (values.keys.any(levels::matches)) values + mapOf(
            NoticeListener.MIGRATED to true, NoticeListener.VERSION to 2
        ) else values

    internal data class Preview(
        val before: Set<String>, val after: Set<String>, val detail: String,
    )

    fun preview(current: Map<String, *>, values: Map<String, Any>, installed: Set<String>): Preview {
        val merged = current + imported(values)
        val effective = merged + NoticeListener.defaults(merged, installed)
        fun bodies(settings: Map<String, *>): Set<String> {
            if (settings[NoticeListener.ENABLED] == false || settings[NoticeListener.BODY] == false)
                return emptySet()
            // Previously configured packages can still post even without a launcher activity.
            return settings.filter { (key, level) -> key.startsWith(NoticeListener.LEVEL) && level == 2 }
                .keys.mapTo(sortedSetOf()) { it.removePrefix(NoticeListener.LEVEL) }
        }
        val before = bodies(current)
        val after = bodies(effective)
        val detail = buildString {
            appendLine("${values.size} 項目を上書きします。通知アクセス許可時の本文表示対象は ${before.size} → ${after.size} アプリです。")
            appendLine("未インストールの保存済み設定を含みます。")
            fun flag(key: String, label: String, default: Boolean = true) {
                fun status(map: Map<String, *>) = if (map[key] as? Boolean ?: default) "オン" else "オフ"
                appendLine("$label　${status(current)} → ${status(effective)}")
            }
            flag(NoticeListener.ENABLED, "通知")
            flag(NoticeListener.BODY, "本文")
            flag(NoticeListener.AUTO, "今後の新規アプリを本文ありで追加")
            flag(NoticeListener.SHOW_MUTED, "ミュート中も表示", false)
            for ((key, label) in listOf("rememberLaunches" to "起動を記録", "contacts" to "連絡先を検索",
                    "events" to "予定を検索", SearchExpansion.SETTINGS to "端末設定を検索",
                    SearchExpansion.DORMANT to "休止中のアプリを検索", SearchExpansion.SHORTCUTS to "アプリのショートカットを検索",
                    "libraryBadges" to "一覧の通知件数")) if (key in values) flag(key, label, key == "rememberLaunches")
            if (values.keys.any { it == "sites" || it == "webEngine" }) appendLine("Web検索先を読み込みます。")
            if (values.keys.any { it.startsWith("fn.") || it.startsWith("gesture.") })
                appendLine("キーやジェスチャーの割り当てを読み込みます。")
            appendLine("履歴、フォルダ、配置は維持します。信頼できるファイルだけを適用してください。")
            if (after != before) {
                fun changes(label: String, packages: Set<String>) {
                    packages.take(40).forEach { appendLine("$label　$it") }
                    if (packages.size > 40) appendLine("$label　ほか ${packages.size - 40} 件")
                }
                changes("本文を表示", after - before)
                changes("本文を非表示", before - after)
            }
        }
        return Preview(before, after, detail)
    }

    fun restore(prefs: SharedPreferences, values: Map<String, Any>) {
        // An older export may omit the selection. Do not orphan a local manual selection.
        if ("scenes" in values && "activeScene" !in values) {
            val selected = prefs.getString("activeScene", "auto") ?: "auto"
            if (selected != "auto" && selected !in sceneIds(values.getValue("scenes") as String))
                throw InvalidSettings("今の場面がファイルにありません。自動に切り替えてから読み込んでください。")
        }
        val restored = imported(values)
        prefs.edit {
            for ((key, value) in restored) {
                when (value) {
                    is Int -> putInt(key, value)
                    is Boolean -> putBoolean(key, value)
                    is String -> putString(key, value)
                    is Set<*> -> putStringSet(key, value.map { it as String }.toSet())
                    else -> error("Unsupported setting")
                }
            }
            NoticeLearning.onRestore(prefs, this, restored)
        }
    }
}
