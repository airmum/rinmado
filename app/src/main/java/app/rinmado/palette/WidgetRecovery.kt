package app.rinmado.palette

import android.app.Activity
import android.app.ActivityManager
import android.content.SharedPreferences
import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject

/**
 * Home is singleTask and stateNotNeeded. Its setup must survive even without a registry callback.
 * For the other activities the registry is authoritative. Keep only an ID reservation per task
 * so that starting Home first after process death cannot retire another task's saved draft.
 */
internal class WidgetRecovery(private val a: Activity, private val prefs: SharedPreferences) {
    private val home = a is HomeActivity
    // Two singleTop activities can appear in one task if another activity is between them.
    private var reservation = java.util.UUID.randomUUID().toString()
    private val key get() = if (home) HOME else TASK + a.taskId + "." + reservation

    fun readReservation(state: Bundle?) {
        if (!home) state?.getString("reservation")?.let { reservation = it }
    }

    fun current(state: Bundle?): Bundle? =
        state?.takeUnless { it.getBoolean("checkpointed") && !prefs.contains(key) }

    fun writeReservation(state: Bundle) {
        if (!home) state.putString("reservation", reservation)
    }

    companion object {
        private const val HOME = "board.homeEdit1"
        private const val TASK = "board.editIds1."
        private var uncertain = false
        fun deferCleanup() { uncertain = true }

        @JvmStatic fun collect(grid: BoardGrid, ids: MutableSet<Int>) {
            for (tile in grid.items) if (tile.key().startsWith("widget:")) {
                val id = BoardGrid.widgetId(tile.key())
                require(id > 0 && tile.key().split(':', limit = 3).size == 3)
                ids.add(id)
            }
        }

        private fun decode(raw: String): Bundle {
            val json = JSONObject(raw)
            val drafts = json.getJSONArray("ids")
            val state = Bundle().apply {
                putBoolean("editing", json.getBoolean("editing"))
                putString("original", json.getString("original"))
                putString("draft", json.getString("draft"))
                putInt("selected", json.getInt("selected"))
                putBundle("host", Bundle().apply {
                    putInt("id", json.getInt("id"))
                    putInt("request", json.getInt("request"))
                    putString("provider", json.getString("provider").ifEmpty { null })
                    putBoolean("abandoned", json.getBoolean("abandoned"))
                    putBoolean("configured", json.getBoolean("configured"))
                    putIntArray("draft", IntArray(drafts.length()) { drafts.getInt(it) })
                })
            }
            // BoardGrid accepts arbitrary shortcut keys. Validate widget references separately,
            // before a failed restoration can release a corrupt reservation.
            val ids = mutableSetOf<Int>()
            collect(BoardGrid.decode(state.getString("original")), ids)
            collect(BoardGrid.decode(state.getString("draft")), ids)
            val host = requireNotNull(state.getBundle("host"))
            val id = host.getInt("id")
            require(id == -1 || id > 0)
            require(requireNotNull(host.getIntArray("draft")).all { it > 0 && it != id })
            return state
        }

        @JvmStatic fun references(prefs: SharedPreferences): Set<Int>? = try {
            check(!uncertain)
            val keep = mutableSetOf<Int>()
            for ((key, value) in prefs.all) when {
                !key.startsWith("board.") || key == HostedWidgets.OWNED -> Unit
                key in BoardViewModel.PLACEMENTS -> collect(BoardGrid.decode(value as String), keep)
                key == HOME -> {
                    val state = decode(value as String)
                    val host = requireNotNull(state.getBundle("host"))
                    val id = host.getInt("id")
                    if (id > 0) keep.add(id)
                    keep.addAll(requireNotNull(host.getIntArray("draft")).asList())
                    collect(BoardGrid.decode(state.getString("original")), keep)
                    collect(BoardGrid.decode(state.getString("draft")), keep)
                }
                key.startsWith(TASK) -> (value as Set<*>).forEach {
                    keep.add((it as String).toInt().also { n -> require(n > 0) })
                }
                else -> error("Unknown placement version")
            }
            keep
        } catch (_: Exception) { null }
    }

    fun restore(): Bundle? = if (home) prefs.getString(HOME, null)?.let(::decode) else null

    fun reserve(state: Bundle): Boolean {
        val host = requireNotNull(state.getBundle("host"))
        val drafts = requireNotNull(host.getIntArray("draft"))
        val id = host.getInt("id")
        val original = requireNotNull(state.getString("original"))
        val draft = requireNotNull(state.getString("draft"))
        val transaction = prefs.edit()
        if (home) {
            val json = JSONObject().put("editing", state.getBoolean("editing"))
                .put("original", original).put("draft", draft).put("selected", state.getInt("selected"))
                .put("id", id).put("request", host.getInt("request"))
                .put("provider", host.getString("provider").orEmpty())
                .put("abandoned", host.getBoolean("abandoned")).put("configured", host.getBoolean("configured"))
                .put("ids", JSONArray(drafts.toList()))
            transaction.putString(key, json.toString())
        } else {
            val ids = drafts.toMutableSet()
            if (id > 0) ids.add(id)
            collect(BoardGrid.decode(original), ids)
            collect(BoardGrid.decode(draft), ids)
            transaction.putStringSet(key, ids.map { it.toString() }.toSet())
        }
        return commit(transaction)
    }

    fun release() {
        if (prefs.contains(key)) commit(prefs.edit().remove(key))
    }

    fun pruneRemovedTasks() {
        val keys = prefs.all.keys.filter { it.startsWith(TASK) }
        if (keys.isEmpty() || references(prefs) == null) return
        val tasks = try {
            a.getSystemService(ActivityManager::class.java).appTasks.map { it.taskInfo.taskId }
        } catch (_: RuntimeException) { return }
        if (a.taskId !in tasks) return
        for (k in keys) if (k.removePrefix(TASK).substringBefore('.').toIntOrNull()?.let { it !in tasks } == true)
            commit(prefs.edit().remove(k))
    }

    private fun commit(editor: SharedPreferences.Editor): Boolean {
        val success = try { editor.commit() } catch (_: RuntimeException) { false }
        if (!success) uncertain = true // preferences may no longer match disk until process restart
        return success
    }
}
