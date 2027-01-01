package app.rinmado.palette

import android.content.SharedPreferences
import androidx.core.content.edit
import app.rinmado.palette.NoticeListener.Item
import kotlin.math.pow
import kotlin.math.roundToInt

/** One value per package. UTC day and a decayed count in thousandths of an open. */
internal object NoticePriority {
    const val MAX_APPS = 200
    private const val UNIT = 1_000
    private const val LIMIT = 32 * UNIT
    private const val BASE = 100_000L

    fun score(value: Long, day: Long): Int {
        val age = day - value / BASE
        val count = value % BASE
        if (age !in 0L..29L || count !in 1L..LIMIT.toLong()) return 0
        return (count * 0.5.pow(age / 14.0)).roundToInt()
    }

    fun opened(value: Long, day: Long) =
        day * BASE + (score(value, day) + UNIT).coerceAtMost(LIMIT)

    // Stable ties inherit the OS snapshot's descending post time and deterministic ID order.
    // Only a relevant history can change the order. Importance always wins over learning.
    fun order(items: List<Item>, importance: Map<String, Int>, scores: Map<String, Int>): List<Item> {
        if (items.size < 2 || items.none { (scores[it.pkg()] ?: 0) > 0 } ||
            items.any { it.id() !in importance }) return items
        return items.sortedWith(compareByDescending<Item> { importance.getValue(it.id()) }
            .thenByDescending { scores[it.pkg()] ?: 0 })
    }
}

/** Called on the main thread by the existing foreground and listener callbacks only. */
internal object NoticeLearning {
    const val ENABLED = "notice.learn"
    const val SCORE = "notice.score:"
    // Bounded process-local duplicate suppression across activity pauses. Never persist these keys.
    private val recent = linkedMapOf<String, String>()
    private fun today() = System.currentTimeMillis() / 86_400_000L

    fun forget(edit: SharedPreferences.Editor, pkg: String) {
        edit.remove(SCORE + pkg)
        recent.values.removeAll { it == pkg }
    }

    fun reset(prefs: SharedPreferences, edit: SharedPreferences.Editor) {
        recent.clear()
        prefs.all.keys.filter { it.startsWith(SCORE) }.forEach { edit.remove(it) }
    }

    fun onRestore(prefs: SharedPreferences, edit: SharedPreferences.Editor, values: Map<String, Any>) {
        if (!prefs.getBoolean(ENABLED, false)) return
        if (values[NoticeListener.ENABLED] == false) return reset(prefs, edit)
        values.forEach { (key, value) ->
            if (key.startsWith(NoticeListener.LEVEL) && value == 0)
                forget(edit, key.removePrefix(NoticeListener.LEVEL))
        }
    }

    @JvmStatic fun revoked(prefs: SharedPreferences) {
        if (!prefs.getBoolean(ENABLED, false)) return
        recent.clear()
        val keys = prefs.all.keys.filter { it.startsWith(SCORE) }
        if (keys.isNotEmpty()) prefs.edit { keys.forEach { remove(it) } }
    }

    /** Purge expired rows on return, even if the user never opens another notification. */
    fun prune(prefs: SharedPreferences, day: Long = today()) {
        if (!prefs.getBoolean(ENABLED, false)) return
        val stale = prefs.all.filter { (key, value) ->
            key.startsWith(SCORE) && (value !is Long || NoticePriority.score(value, day) == 0 ||
                NoticeListener.level(prefs, key.removePrefix(SCORE)) == 0)
        }
        if (stale.isNotEmpty()) prefs.edit {
            stale.keys.forEach { forget(this, it.removePrefix(SCORE)) }
        }
    }

    fun record(prefs: SharedPreferences, item: Item, day: Long = today()) {
        if (!prefs.getBoolean(ENABLED, false) || !prefs.getBoolean(NoticeListener.ENABLED, true) ||
            NoticeListener.level(prefs, item.pkg()) == 0 || item.identity in recent) return
        val key = SCORE + item.pkg()
        val rows = prefs.all.filterKeys { it.startsWith(SCORE) }
        val next = NoticePriority.opened(rows[key] as? Long ?: 0, day)
        prefs.edit {
            putLong(key, next)
            if (key !in rows && rows.size >= NoticePriority.MAX_APPS) {
                // Evict the weakest old entry, preferring older rows on equal scores.
                val weakest = rows.entries.minWith(compareBy<Map.Entry<String, *>> {
                    NoticePriority.score(it.value as? Long ?: 0, day)
                }.thenBy { it.value as? Long ?: 0 }.thenBy { it.key })
                forget(this, weakest.key.removePrefix(SCORE))
            }
        }
        recent[item.identity] = item.pkg()
        if (recent.size > 512) recent.remove(recent.keys.first())
    }

    fun scores(prefs: SharedPreferences, items: List<Item>, day: Long = today()): Map<String, Int> =
        if (!prefs.getBoolean(ENABLED, false)) emptyMap() else {
            val saved = prefs.all
            items.map { it.pkg() }.distinct().associateWith { pkg ->
                NoticePriority.score(saved[SCORE + pkg] as? Long ?: 0, day)
            }
        }
}
