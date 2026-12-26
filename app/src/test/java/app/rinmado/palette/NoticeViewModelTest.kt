package app.rinmado.palette

import app.rinmado.palette.NoticeListener.Item
import app.rinmado.palette.ui.components.advance
import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime

class NoticeViewModelTest {
    private fun item(id: String, time: Long = 1, clearable: Boolean = true) =
        Item(id, "sample", time, "配送", "", "荷物のお知らせ", "荷物のお知らせ", "", true, clearable, false)

    @Test fun advanceOnceAndResetOnNewSnapshot() {
        val model = NoticeViewModel()
        val first = listOf(item("b"), item("a"))
        model.accept(first)
        fun advance() = model.updateStrip { it.advance(model.state.value.items.size) }
        advance()
        model.accept(first)
        assertEquals(1, model.state.value.strip.index)
        advance()
        assertEquals(0, model.state.value.strip.index)
        assertTrue(model.state.value.strip.cycleComplete)
        advance()
        assertEquals(0, model.state.value.strip.index)
        model.accept(listOf(item("c")) + first)
        assertFalse(model.state.value.strip.cycleComplete)
        advance()
        assertEquals(1, model.state.value.strip.index)
        model.accept(first)
        assertEquals(0, model.state.value.strip.index)
    }

    @Test fun dismissalReconcilesReplacementAndSkipsStaleRequest() {
        val model = NoticeViewModel()
        val shown = item("a")
        val ongoing = item("b", clearable = false)
        val replacement = item("a", time = 2)
        model.accept(listOf(shown, ongoing))
        model.select(shown.identity)
        assertEquals(1, model.dismissChecked(listOf(shown, ongoing), {
            assertEquals(listOf(shown), it)
            1
        }, { model.accept(listOf(replacement)) }))
        assertEquals(listOf(replacement), model.state.value.items)
        assertNotEquals(model.state.value.detailId, replacement.identity)
        assertEquals(0, model.dismissChecked(listOf(shown), { error("stale") }, { model.accept(emptyList()) }))
        assertTrue(model.state.value.items.isEmpty())
    }

    @Test fun pauseAndRevocationDropAllContent() {
        val model = NoticeViewModel()
        val items = listOf(item("a"))
        model.accept(items, permitted = false)
        assertTrue(model.state.value.items.isEmpty())
        model.accept(items, enabled = false)
        assertTrue(model.state.value.items.isEmpty())
        model.accept(items)
        model.select(items.single().identity)
        model.pause()
        assertEquals(NoticeState(), model.state.value)
    }

    @Test fun snoozeChoicesAccountForMidnightAndExpiredTime() {
        val now = ZonedDateTime.parse("2026-12-22T18:30:00+09:00")
        listOf(15L, 60L, 30L, 810L).forEachIndexed { index, minutes ->
            assertEquals(minutes * 60_000L, snoozeMillis(index, now))
        }
        assertEquals(0L, snoozeMillis(2, now.plusMinutes(30)))
    }
}
