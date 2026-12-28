package app.rinmado.palette

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.os.Bundle
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetLifecycleTest {
    private val controller = Robolectric.buildActivity(PaletteActivity::class.java).create()
    private val a = controller.get()
    private val prefs = a.prefs
    private val calls = mutableListOf<String>()

    private fun host(name: String) = HostedWidgets(a.widgets, object : AppWidgetHost(a, 1849) {
        override fun startListening() { calls += "start $name" }
        override fun stopListening() { calls += "stop $name" }
        override fun deleteAppWidgetId(id: Int) { calls += "delete $id" }
    })

    private fun grid(id: Int) = "grid3:4:76\nwidget:$id:fixture/.Provider\t0\t0\t1\t1"

    @Test fun staleRegistryCannotResurrectCancelledCheckpoints() {
        val recovery = WidgetRecovery(a, prefs)
        val state = Bundle().apply {
            putBoolean("checkpointed", true)
            putString("original", grid(8))
            putString("draft", grid(8))
            putBundle("host", Bundle().apply {
                putInt("id", -1)
                putIntArray("draft", intArrayOf())
            })
        }
        check(recovery.reserve(state))
        recovery.writeReservation(state)
        val next = WidgetRecovery(a, prefs)
        next.readReservation(state)
        check(next.current(state) != null)
        recovery.release()
        check(next.current(state) == null)
    }

    @Test fun overlappingStopAndTranslucentReturnKeepTheFrontCallback() {
        val home = host("home")
        val other = host("other")
        home.listen(true)
        other.listen(true)
        home.listen(false)
        check(calls == listOf("start home", "start other"))
        home.listen(true)
        other.foreground()
        other.listen(false)
        home.foreground()
        home.close(false)
        other.close(false)
        check(calls == listOf("start home", "start other", "start home", "start other", "start home", "stop home"))
    }

    @Test fun orphanSweepProtectsAllVersionsDraftAndPendingAndWaitsForRepair() {
        val host = host("home")
        prefs.edit().putStringSet(HostedWidgets.OWNED, (1..7).map { it.toString() }.toSet())
            .putString(BoardViewModel.CURRENT, grid(1)).putString(BoardViewModel.PREVIOUS, grid(2))
            .putString("board.v1", grid(3)).putString("board.v2", "broken").commit()
        check(host.restoreState(Bundle().apply {
            putInt("id", 5)
            putInt("request", HostedWidgets.BIND)
            putString("provider", "fixture/.Provider")
            putIntArray("draft", intArrayOf(6))
        }))
        host.startEdit()
        host.reconcile()
        check(calls.isEmpty())
        prefs.edit().putString("board.v2", grid(4).replace("widget:4", "widget:x")).commit()
        host.reconcile()
        check(calls.isEmpty())
        prefs.edit().putString("board.v2", grid(4)).commit()
        host.reconcile()
        check(calls == listOf("delete 7"))
        host.close(false)
        check(calls.toSet() == setOf("delete 5", "delete 6", "delete 7"))
    }

    @Test fun homeCheckpointSurvivesWithoutRegistryAndOtherActivityCannotReclaimIt() {
        val home = Robolectric.buildActivity(HomeActivity::class.java).get()
        val storage = WidgetRecovery(home, prefs)
        val host = host("other")
        prefs.edit().putStringSet(HostedWidgets.OWNED, setOf("21", "22", "23")).commit()
        val state = Bundle().apply {
            putBoolean("editing", true)
            putString("original", grid(21))
            putString("draft", grid(22))
            putBundle("host", Bundle().apply {
                putInt("id", 23)
                putInt("request", HostedWidgets.CONFIG)
                putString("provider", "fixture/.Provider")
                putIntArray("draft", intArrayOf(22))
            })
        }
        check(storage.reserve(state))
        host.reconcile()
        check(calls.isEmpty())
        val recovered = checkNotNull(WidgetRecovery(home, prefs).restore())
        check(recovered.getString("draft") == grid(22))
        check(recovered.getBundle("host")?.getInt("id") == 23)
        check(recovered.getBundle("host")?.getInt("request") == HostedWidgets.CONFIG)
        storage.release()
        host.reconcile()
        check(calls.toSet() == setOf("delete 21", "delete 22", "delete 23"))
    }

    @Test fun homeRecreatedWithoutSavedInstanceStateKeepsDraftUntilExplicitDiscard() {
        val first = Robolectric.buildActivity(HomeActivity::class.java).create().start()
        val board = first.get().widgets
        board.begin()
        prefs.edit().putStringSet(HostedWidgets.OWNED, setOf("31")).commit()
        check(board.host.restoreState(Bundle().apply {
            putInt("id", -1)
            putIntArray("draft", intArrayOf(31))
        }))
        check(board.add("widget:31:fixture/.Provider", 1, 1))
        first.stop().destroy()
        host("other").reconcile()
        check(calls.isEmpty())
        val second = Robolectric.buildActivity(HomeActivity::class.java).create().start()
        val restored = second.get().widgets
        check(restored.editing && restored.data?.widgetIds() == setOf(31))
        restored.discard()
        check(prefs.getStringSet(HostedWidgets.OWNED, emptySet()).isNullOrEmpty())
        second.stop().destroy()
    }

    @Test fun newerLayoutRequiresExplicitDraftDiscard() {
        val first = Robolectric.buildActivity(HomeActivity::class.java).create().start()
        first.get().widgets.begin()
        first.stop().destroy()
        prefs.edit().putString(BoardViewModel.CURRENT, grid(37)).commit()
        val second = Robolectric.buildActivity(HomeActivity::class.java).create().start()
        val board = second.get().widgets
        check(board.conflict && !board.editing && prefs.contains("board.homeEdit1"))
        board.begin()
        check(!board.editing)
        board.discardConflict()
        check(board.editing && board.original == grid(37) && !prefs.contains("board.homeEdit1"))
        board.discard()
        second.stop().destroy()
    }

    @Test fun completionAfterDiscardWarnsAndRemovesOnlyTheUncommittedId() {
        a.widgets.begin()
        val host = host("home")
        prefs.edit().putStringSet(HostedWidgets.OWNED, setOf("5")).commit()
        check(host.restoreState(Bundle().apply {
            putInt("id", 5)
            putInt("request", HostedWidgets.BIND)
            putString("provider", "fixture/.Provider")
            putIntArray("draft", intArrayOf())
        }))
        host.discard()
        host.result(HostedWidgets.BIND, Activity.RESULT_OK, null)
        check(a.widgets.model.state.value.message != null && calls == listOf("delete 5"))
        a.widgets.discard()
    }
}
