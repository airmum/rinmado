package app.rinmado.palette

import android.os.Looper
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.rinmado.palette.DeviceIndex.Entry
import app.rinmado.palette.DeviceIndex.Kind
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeViewModelTest {
    private val first = Entry("a", "Calendar", "", Kind.APP, null, null)
    private val second = Entry("b", "Camera", "", Kind.APP, null, null)

    @Test fun fnDoesNotSurviveInputSwitchOrReset() {
        val vm = HomeViewModel(Finder { emptyList() })
        vm.keyboard(app.rinmado.palette.ui.components.AbcKeyboardMode.Fn)
        vm.input(true)
        vm.input(false)
        assertEquals(app.rinmado.palette.ui.components.AbcKeyboardMode.Letters, vm.state.value.mode)
        vm.keyboard(app.rinmado.palette.ui.components.AbcKeyboardMode.Fn)
        vm.reset()
        assertEquals(app.rinmado.palette.ui.components.AbcKeyboardMode.Letters, vm.state.value.mode)
    }

    @Test fun idleTypeSelectOpenClear() {
        val called = CountDownLatch(1)
        val vm = HomeViewModel(Finder { query ->
            check(query == "c")
            called.countDown()
            listOf(first, second)
        })
        assertFalse(vm.state.value.editing)
        vm.type("c")
        assertTrue(vm.state.value.editing)
        assertTrue(called.await(3, TimeUnit.SECONDS))
        for (i in 0..100) {
            shadowOf(Looper.getMainLooper()).idle()
            if (!vm.state.value.busy) break
            Thread.sleep(5)
        }
        assertEquals(first, vm.state.value.selected)
        vm.select(1)
        var opened: Entry? = null
        vm.enter { opened = it }
        assertEquals(second, opened)
        vm.type("")
        assertFalse(vm.state.value.editing)
        assertTrue(vm.state.value.hits.isEmpty())
        vm.input(true)
        assertTrue(vm.state.value.ime)
        vm.input(false)
        assertFalse(vm.state.value.editing)
    }

    @Test fun rejectLateResultsAndCancelDelayedEnter() {
        val vm = HomeViewModel()
        val old = vm.begin(TextFieldValue("c"))
        var opened = false
        vm.enter { opened = true }
        val current = vm.begin(TextFieldValue("ca"))
        vm.publish(current, listOf(second))
        vm.publish(old, listOf(first))
        assertEquals(second, vm.state.value.selected)
        assertFalse(opened)
        vm.reset()
        vm.publish(current, listOf(second))
        assertEquals(HomeState(), vm.state.value)
    }

    @Test fun rapidTypingAndDeletionNeverExecuteAnOlderQuery() {
        val store = ViewModelStore()
        val vm = ViewModelProvider.create(store, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                HomeViewModel(Finder { query -> listOf(if (query == "ca") second else first) }) as T
        })[HomeViewModel::class]
        try {
            repeat(50) {
                vm.type("c")
                assertEquals("c", vm.state.value.value.text)
                vm.type("a")
                assertEquals("ca", vm.state.value.value.text)
                vm.type("")
                assertEquals("c", vm.state.value.value.text)
                vm.type("")
                assertEquals("", vm.state.value.value.text)
                assertTrue(vm.state.value.hits.isEmpty())
            }
            vm.type("c")
            vm.type("a")
            for (i in 0..100) {
                shadowOf(Looper.getMainLooper()).idle()
                if (!vm.state.value.busy) break
                Thread.sleep(5)
            }
            assertEquals("ca", vm.state.value.value.text)
            assertEquals(second, vm.state.value.selected)
            var opened: Entry? = null
            vm.enter { opened = it }
            assertEquals(second, opened)
        } finally {
            store.clear()
        }
    }
}
