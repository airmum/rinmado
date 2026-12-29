package app.rinmado.palette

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
class CalculationPriorityTest {
    @Test fun exactAppAndExplicitArithmeticUseProductionSearchFlags() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("calc-rank", Context.MODE_PRIVATE)
        val habits = Personalization(app, prefs)
        val engine = SearchEngine(prefs, habits)
        val name = DeviceIndex.Entry("app:store", "7-11", "", DeviceIndex.Kind.APP, null, null)
        val alias = DeviceIndex.Entry("app:storeAlias", "店舗", "7-11", DeviceIndex.Kind.APP, null, null)
        val popular = DeviceIndex.Entry("app:partial", "7-11 Shop", "", DeviceIndex.Kind.APP, null, null)
        val index = listOf(name, alias, popular).map {
            SearchEngine.MATCH.index(it, it.title(), it.alias(), 0, if (it == popular) 999 else 1)
        }
        fun search(text: String) = engine.find(index, text, false, Habits.CONTEXT, emptyList(), 0).entries()
        assertEquals(setOf(name.id(), alias.id()), search("7-11").take(2).map { it.id() }.toSet())
        assertEquals(DeviceIndex.Kind.CALC, search("7-11")[2].kind())
        assertEquals(DeviceIndex.Kind.CALC, search("=7-11").first().kind())
        assertEquals(DeviceIndex.Kind.CALC, search("2*3").first().kind())
    }
}
