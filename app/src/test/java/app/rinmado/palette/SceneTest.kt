package app.rinmado.palette

import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class SceneTest {
    @Test fun sceneChipExplainsTheActiveCondition() {
        val morning = Habits.Scene("am", "平日の朝", 2, 420, 540)
        fun label(s: Habits.Scene, reason: String) = sceneChip(s, reason, "よく開く順")
        assertEquals("平日の朝・名前順", sceneChip(morning, "時間帯", "名前順"))
        assertEquals("通常・よく開く順", label(Habits.DEFAULT_SCENE, "通常"))
        assertEquals("平日の朝・7〜9時によく開く順", label(morning, "時間帯"))
        assertEquals("平日の朝・Wi-Fi接続中によく開く順", label(morning, "Wi-Fi"))
        assertEquals("平日の朝・よく開く順", label(morning, "手動"))
        assertEquals("夜・22時30分〜翌6時によく開く順",
            label(Habits.Scene("pm", "夜", 1, 1350, 360), "時間帯"))
    }

    @Test fun manualThenConnectedThenScheduledAndFallback() {
        val time = ZonedDateTime.parse("2026-12-22T08:30:00+09:00")
        val scheduled = Habits.Scene("time", "朝", 1, 420, 540)
        val home = Habits.Scene("home", "家", 0, 0, 0)
        val car = Habits.Scene("car", "車", 0, 0, 0)
        val list = listOf(scheduled, home, car)
        val matches = setOf("car", "home")
        assertEquals(car, Habits.active(list, "car", time, matches))
        assertEquals(Habits.DEFAULT_SCENE, Habits.active(list, "default", time, matches))
        assertEquals(home, Habits.active(list, "auto", time, matches))
        assertEquals(car, Habits.active(list.reversed(), "auto", time, matches))
        assertEquals(scheduled, Habits.active(list, "auto", time, emptySet()))
        assertEquals(Habits.DEFAULT_SCENE, Habits.active(list, "auto", time.plusHours(1), emptySet()))
    }
}
