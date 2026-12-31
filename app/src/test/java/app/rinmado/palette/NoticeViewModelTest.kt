package app.rinmado.palette

import app.rinmado.palette.NoticeListener.Item
import app.rinmado.palette.ui.components.advance
import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime

class NoticeViewModelTest {
    private fun item(id: String, time: Long = 1, clearable: Boolean = true) =
        Item(id, "sample", time, "配送", "", "荷物のお知らせ", "荷物のお知らせ", "", true, clearable, false)

    @Test fun emptyFilterNeverWidensAndDoesNotDismissNewArrivals() {
        val model = NoticeViewModel()
        val a = item("a")
        val other = Item("b", "other", 1, "B", "", "", "", "", false, true, false)
        model.accept(listOf(a, other))
        val selected = model.state.value.filtered("sample")
        assertEquals(listOf(a), selected)
        model.accept(listOf(other))
        assertTrue(model.state.value.filtered("sample").isEmpty())
        model.accept(listOf(other, item("a", time = 2)))
        assertEquals(0, model.dismissChecked(selected, { error("different notification") }, {}))
    }

    @Test fun draftSurvivesRefreshButNotLeaveRemovalOrRevocation() {
        val model = NoticeViewModel()
        fun notice(time: Long) = Item("a", "chat", time, "A", "", "", "", "", true, true, true)
        val a = notice(1)
        for (reset in listOf<() -> Unit>({ model.pause() }, { model.clearDrafts() },
            { model.accept(emptyList()) }, { model.accept(listOf(a), permitted = false) })) {
            model.accept(listOf(a))
            model.editDraft(a, "返信")
            model.accept(listOf(notice(2)))
            assertEquals("返信", model.draft(notice(2)))
            reset()
            assertEquals("", model.draft(a))
        }
    }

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

    @Test fun noticeBeingReadSurvivesNewArrivalAndPayloadChanges() {
        val model = NoticeViewModel()
        val first = item("a")
        val second = item("b")
        model.accept(listOf(first, second))
        model.updateStrip { it.copy(index = 1, interactionActive = true) }
        model.accept(listOf(item("new"), first, second))
        assertEquals(second, model.state.value.items[model.state.value.strip.index])
        val changed = Item("b", "sample", 1, "配送", "新しいタイトル", "更新", "更新", "", true, true, false)
        model.accept(listOf(item("new"), first, changed))
        assertEquals(changed, model.state.value.items[model.state.value.strip.index])
        model.accept(listOf(first))
        assertEquals(0, model.state.value.strip.index)
        model.accept(listOf(first), permitted = false)
        assertTrue(model.state.value.items.isEmpty())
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
