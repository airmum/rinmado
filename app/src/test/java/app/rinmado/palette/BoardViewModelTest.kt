package app.rinmado.palette

import app.rinmado.palette.BoardViewModel.Companion.CURRENT
import app.rinmado.palette.BoardViewModel.Companion.PREVIOUS
import org.junit.Assert.*
import org.junit.Test

class BoardViewModelTest {
    private class MemoryStore : BoardStore {
        val values = mutableMapOf<String, Any>()
        var writable = true
        override fun read(key: String) = values[key]
        override fun write(current: String, previous: String): Boolean {
            if (!writable) return false
            values[CURRENT] = current
            values[PREVIOUS] = previous
            return true
        }
    }

    private fun grid(id: Int) = "grid3:4:76\nwidget:$id:fixture/.Provider\t0\t0\t1\t1"

    @Test fun coverHidesControlsWithoutRecenteringEveryDrop() {
        val grid = BoardGrid.homeDefault()
        assertTrue(grid.add("widget:8:fixture/.Provider", 2, 2))
        assertEquals(2, grid.coverStart(0))
        val i = grid.items.lastIndex
        val remote = grid.items[i]
        assertTrue(grid.place(i, remote.at(0, 3, 2, 2)))
        assertEquals(2, grid.coverStart(0))
        assertTrue(grid.place(i, remote.at(2, 0, 1, 1)))
        assertEquals(0, grid.coverStart(0))
    }

    @Test fun inlineMovesAreAtomicAndDoNotStartAnEditor() {
        val store = MemoryStore()
        val model = BoardViewModel(store)
        val start = model.state.value.grid!!
        assertFalse(start.items.any { it.key() == "settings" })
        val first = start.items.first()
        val moved = first.at(1, 0, 1, 1)
        assertNotNull(model.placeOnHome(start, 0, moved))
        assertFalse(model.state.value.editing)
        assertEquals("sound", model.state.value.grid!!.items[1].key())
        assertEquals(0, model.state.value.grid!!.items[1].x())
        val grid = model.state.value.grid!!
        assertNull(model.placeOnHome(start, 0, first))
        assertNull(model.placeOnHome(grid, 0, moved.at(1, 0, 1, 2)))
        val wide = moved.at(1, 0, 2, 1)
        store.writable = false
        assertNull(model.placeOnHome(grid, 0, wide))
        assertEquals(moved, BoardViewModel(store).state.value.grid!!.items[0])
        store.writable = true
        assertNotNull(model.placeOnHome(grid, 0, wide))
        assertEquals(wide, BoardViewModel(store).state.value.grid!!.items[0])
        store.values[CURRENT] = grid(42)
        assertNull(model.placeOnHome(model.state.value.grid!!, 0, first))
        assertEquals(grid(42), store.values[CURRENT])
    }

    @Test fun saveReloadAndRecoverKeepOnePreviousGeneration() {
        val store = MemoryStore()
        store.values[PREVIOUS] = grid(7)
        store.values[CURRENT] = grid(8)
        val model = BoardViewModel(store)
        model.begin()
        model.select(0)
        model.remove()
        assertTrue(model.add("widget:9:fixture/.Provider", 1, 1))
        assertEquals(grid(8), store.values[CURRENT])
        assertEquals(setOf(7), model.save())
        assertEquals(grid(8), store.values[PREVIOUS])
        assertEquals(setOf(9), BoardViewModel(store).state.value.grid!!.widgetIds())
        store.values[CURRENT] = "broken"
        model.reload()
        assertTrue(model.state.value.recovering)
        assertNull(model.save())
        assertTrue(model.recover())
        assertEquals(grid(8), store.values[CURRENT])
        assertEquals(grid(8), store.values[PREVIOUS])
        assertFalse(model.state.value.recovering)
    }

    @Test fun damagedAndConcurrentWritesStayUntouched() {
        val store = MemoryStore()
        store.values[CURRENT] = 5
        val model = BoardViewModel(store)
        model.begin()
        assertNull(model.state.value.grid)
        assertFalse(model.recover())
        assertNull(model.save())
        store.values["board.v2"] = grid(11)
        model.reload()
        store.values["board.v2"] = grid(12)
        assertFalse(model.recover())
        assertEquals(5, store.values[CURRENT])
        model.reload()
        assertTrue(model.recover())
        model.begin()
        store.values[CURRENT] = grid(13)
        assertNull(model.save())
        assertEquals(grid(13), store.values[CURRENT])
    }

    @Test fun cancelFailedSaveAndRestoreDraft() {
        val store = MemoryStore()
        store.values["board.v1"] = grid(8)
        val model = BoardViewModel(store)
        model.begin()
        model.add("clock", 1, 1)
        val draft = model.state.value.grid!!.encode()
        store.writable = false
        assertNull(model.save())
        assertTrue(model.state.value.editing)
        model.reload()
        assertEquals(grid(8), model.state.value.grid!!.encode())
        assertFalse(model.restore(grid(11), draft, 1))
        assertTrue(model.restore(grid(8), draft, 1))
        assertEquals(1, model.state.value.selected)
        assertEquals(draft, model.state.value.grid!!.encode())
        store.writable = true
        assertEquals(emptySet<Int>(), model.save())
        assertEquals(grid(8), store.values["board.v1"])
        assertEquals(draft, store.values[CURRENT])
    }

    @Test fun swapAndUndoPreserveWidgetIdsAndRespectSizes() {
        val store = MemoryStore()
        store.values[CURRENT] = grid(3) + "\nwidget:8:fixture/.Provider\t1\t0\t1\t1"
        val model = BoardViewModel(store)
        model.begin()
        val before = model.state.value.grid!!
        val first = before.items.first()
        model.select(0)
        assertEquals(-1, before.swapTarget(0, first.at(0, 0, 2, 1)))
        model.drop(first.at(1, 0, 1, 1), null)
        val swapped = model.state.value.grid!!
        assertEquals(listOf(1, 0), swapped.items.map { it.x() })
        assertEquals(setOf(3, 8), swapped.widgetIds())
        assertEquals(swapped.encode(), BoardGrid.decode(swapped.encode()).encode())
        model.remove()
        model.undo()
        assertEquals(swapped.encode(), model.state.value.grid!!.encode())
        model.undo()
        assertEquals(before.encode(), model.state.value.grid!!.encode())
        assertFalse(model.state.value.canUndo)
    }

    @Test fun invalidDropDoesNotMutateTheDraft() {
        val model = BoardViewModel(MemoryStore())
        model.begin()
        model.select(0)
        val before = model.state.value.grid!!
        val tile = before.items.first()
        val invalid = tile.at(0, 1, tile.w(), tile.h())
        model.preview(invalid, "重なります")
        assertNull(model.save())
        model.drop(invalid, "重なります")
        assertEquals(tile, model.state.value.grid!!.items.first())
        val valid = tile.at(0, before.depth(), tile.w(), tile.h())
        model.drop(valid, null)
        assertEquals(valid, model.state.value.grid!!.items.first())
        assertEquals(tile, before.items.first())
    }
}
