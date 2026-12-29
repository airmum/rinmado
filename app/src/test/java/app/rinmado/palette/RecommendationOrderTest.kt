package app.rinmado.palette

import android.content.ComponentName
import android.content.Context
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecommendationOrderTest {
    @Test fun launchKeepsPositionsUntilNextScreenAndExplicitChangesApplyImmediately() {
        val app = RuntimeEnvironment.getApplication()
        val p = app.getSharedPreferences("recommendation", Context.MODE_PRIVATE)
        val habits = Personalization(app, p)
        val now = ZonedDateTime.now()
        val order = RecommendationOrder()
        val selection = HabitSettings.Selection(Habits.DEFAULT_SCENE, "通常", true)
        fun entry(name: String) = DeviceIndex.Entry("app:$name/.Main", name, "", DeviceIndex.Kind.APP,
            null, ComponentName(name, "$name.Main"))
        val a = entry("Alpha")
        val b = entry("Beta")
        fun arrange(entries: List<DeviceIndex.Entry> = listOf(a,b)) = order.arrange(entries, habits, p, selection,
            now, habits.historySnapshot(System.currentTimeMillis()), Personalization.learningRevision(), order.screenCycle(), Habits.FREQUENT)
        assertEquals(listOf(a,b), arrange())
        habits.record(b.id(), b.icon().packageName, System.currentTimeMillis(), "default", "")
        assertEquals(listOf(a,b), arrange())
        // A temporarily unconfirmed reading of the same scene does not reorder its icons.
        assertEquals(listOf(a,b), order.arrange(listOf(a,b), habits, p,
            HabitSettings.Selection(Habits.DEFAULT_SCENE, "未取得", false), now,
            habits.historySnapshot(System.currentTimeMillis()), Personalization.learningRevision(),
            order.screenCycle(), Habits.FREQUENT))
        val fresh = a.copyForTest("Alpha renamed")
        assertEquals(listOf(fresh,b), arrange(listOf(fresh,b)))
        order.nextScreen()
        assertEquals(listOf(b,a), arrange())
        habits.rule("default", a.id(), Personalization.PIN)
        assertEquals(listOf(a,b), arrange())
        habits.rule("default", a.id(), Personalization.HIDE)
        assertEquals(listOf(b), arrange())
    }

    private fun DeviceIndex.Entry.copyForTest(title: String) =
        DeviceIndex.Entry(id(), title, alias(), kind(), action(), icon(), detail())
}
