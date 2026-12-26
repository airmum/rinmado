package app.rinmado.palette

import androidx.lifecycle.ViewModel
import app.rinmado.palette.BoardGrid.Tile
import app.rinmado.palette.ui.components.InlineMessageData
import app.rinmado.palette.ui.components.InlineMessageKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal interface BoardStore {
    fun read(key: String): Any?
    fun write(current: String, previous: String): Boolean
}

internal data class BoardState(
    val grid: BoardGrid?,
    val recovering: Boolean = false,
    val editing: Boolean = false,
    val selected: Int = -1,
    val preview: Tile? = null,
    val message: InlineMessageData? = null,
    val reveal: Int = 0,
    val canUndo: Boolean = false,
)

/** Published grids are snapshots. A drag only changes the preview until a valid drop. */
internal class BoardViewModel(private val store: BoardStore) : ViewModel() {
    companion object {
        const val CURRENT = "board.v3"
        const val PREVIOUS = "board.previous3"
        @JvmField val PLACEMENTS = listOf(CURRENT, PREVIOUS, "board.v2", "board.v1")
    }

    private val observed = linkedMapOf<String, Any?>()
    var original: String? = null
        private set
    private val mutable = MutableStateFlow(BoardState(null))
    val state = mutable.asStateFlow()
    private var current: BoardState
        get() = mutable.value
        set(value) { mutable.value = value }
    private var sequence = 0
    private val undo = ArrayDeque<Pair<BoardGrid, Int>>()

    init { reload() }

    private fun decode(value: Any?): BoardGrid? = try {
        (value as? String)?.let { BoardGrid.decode(it) }
    } catch (_: IllegalArgumentException) { null }

    fun reload() {
        undo.clear()
        observed.clear()
        original = null
        var damaged = false
        for (key in PLACEMENTS) {
            val value = store.read(key)
            observed[key] = value
            if (value == null) continue
            val grid = decode(value)
            if (grid != null) {
                original = value as String
                current = BoardState(grid, recovering = damaged || key == PREVIOUS)
                return
            }
            damaged = true
        }
        val initial = if (damaged) null else BoardGrid.homeDefault()
        original = initial?.encode()
        current = BoardState(initial)
    }

    fun begin() {
        if (current.editing) return
        reload()
        if (current.grid != null && !current.recovering) current = current.copy(editing = true)
    }

    fun restore(source: String?, draft: String?, selected: Int): Boolean {
        val grid = decode(draft) ?: return false
        if (current.recovering || source == null || original != source) return false
        current = BoardState(grid, editing = true, selected = selected.takeIf { it in grid.items.indices } ?: -1)
        return true
    }

    private fun write(next: String): Boolean {
        if (observed.any { (key, value) -> store.read(key) != value }) {
            warn("別の画面で配置が変わりました。取消で読み直してください")
            return false
        }
        if (decode(next) == null || !store.write(next, original ?: return false)) {
            warn("配置を保存できませんでした")
            return false
        }
        reload()
        return true
    }

    // Home gestures commit once on release. A draft never crosses screens or rotation.
    fun placeOnHome(source: BoardGrid, index: Int, next: Tile): Set<Int>? {
        if (current.editing || current.recovering || current.grid !== source) return null
        val old = source.items.getOrNull(index) ?: return null
        if (old.key() != next.key() || old == next) return null
        val grid = copyGrid()
        if (!grid.place(index, next)) return null
        val expired = decode(store.read(PREVIOUS))?.widgetIds().orEmpty()
        return if (write(grid.encode())) expired else null
    }

    fun recover(): Boolean = current.recovering && write(requireNotNull(original))

    // Empty set is a successful save with nothing to retire. Null means keep editing.
    fun save(): Set<Int>? {
        if (!current.editing || current.preview != null) return null
        val expired = decode(store.read(PREVIOUS))?.widgetIds().orEmpty()
        return if (write(requireNotNull(current.grid).encode())) expired else null
    }

    fun warn(reason: String) {
        current = current.copy(message = InlineMessageData((++sequence).toString(), reason, InlineMessageKind.Warning))
    }
    fun clear(id: String) {
        if (current.message?.id == id) current = current.copy(message = null)
    }

    fun select(index: Int) {
        if (current.editing && index in requireNotNull(current.grid).items.indices)
            current = current.copy(selected = index, preview = null, message = null)
    }

    fun reflow(columns: Int, height: Int, allowed: (Tile, BoardGrid) -> Boolean) {
        if (!current.editing) return
        val grid = try { requireNotNull(current.grid).reflow(columns, height) }
        catch (_: IllegalArgumentException) { return warn("配置できません") }
        if (grid.items.any { it.key().startsWith("widget:") && !allowed(it, grid) })
            return warn("サイズを変更できないウィジェットがあります")
        publish(grid, current.selected)
    }

    private fun copyGrid(): BoardGrid {
        val old = requireNotNull(current.grid)
        return BoardGrid(old.columns, old.heightDp).also { it.items.addAll(old.items) }
    }
    fun deselect() {
        if (current.editing && current.preview == null)
            current = current.copy(selected = -1, message = null)
    }
    fun undo() {
        if (!current.editing || current.preview != null || undo.isEmpty()) return
        val (grid, index) = undo.removeLast()
        current = BoardState(grid, editing = true, selected = index, reveal = current.reveal + 1, canUndo = undo.isNotEmpty())
    }
    private fun publish(grid: BoardGrid, index: Int) {
        if (undo.size == 24) undo.removeFirst()
        undo.addLast(requireNotNull(current.grid) to current.selected)
        current = BoardState(grid, editing = true, selected = index, reveal = current.reveal + 1, canUndo = true)
    }
    fun add(key: String, w: Int, h: Int): Boolean {
        if (!current.editing) return false
        val grid = copyGrid()
        if (!grid.add(key, w, h)) return false
        publish(grid, grid.items.lastIndex)
        return true
    }
    fun remove() {
        if (!current.editing || current.selected < 0) return
        val grid = copyGrid()
        grid.items.removeAt(current.selected)
        publish(grid, -1)
    }
    fun preview(tile: Tile?, reason: String?) {
        if (!current.editing) return
        current = current.copy(preview = tile, message = null)
        if (reason != null) warn(reason)
    }
    fun drop(tile: Tile, reason: String?) {
        if (!current.editing || current.selected < 0) return
        preview(null, reason)
        if (reason != null) return
        val grid = copyGrid()
        if (grid.items[current.selected] == tile) return
        if (grid.place(current.selected, tile)) publish(grid, current.selected)
        else warn("この場所には配置できません")
    }
}
