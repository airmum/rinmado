package app.rinmado.palette

import android.content.ComponentName
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.widget.ImageView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IconBindingTest {
    private fun drain() {
        val executor = AppIcons::class.java.getDeclaredField("worker").apply { isAccessible = true }.get(null) as Executor
        val complete = CountDownLatch(1)
        executor.execute { complete.countDown() }
        assertTrue(complete.await(10, TimeUnit.SECONDS))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun rapidRebindingAndInvalidationNeverApplyAnOldPicture() {
        val app = RuntimeEnvironment.getApplication()
        val component = ComponentName(app, PaletteActivity::class.java)
        val view = ImageView(app)
        val oldStyle = IconSpec(0, 1, Color.BLACK, Color.RED)
        val newStyle = IconSpec(2, 3, Color.WHITE, Color.GREEN)
        AppIcons.bind(view, component, oldStyle, 96)
        AppIcons.invalidate()
        shadowOf(Looper.getMainLooper()).idle()
        AppIcons.bind(view, component, newStyle, 72)
        drain()
        val bitmap = (view.drawable as BitmapDrawable).bitmap
        assertEquals(72, bitmap.width)
        val expected = newStyle.render(app.packageManager.getActivityIcon(component), 72)
        val actualPixels = IntArray(72 * 72)
        val expectedPixels = IntArray(72 * 72)
        bitmap.getPixels(actualPixels, 0, 72, 0, 0, 72, 72)
        expected.getPixels(expectedPixels, 0, 72, 0, 0, 72, 72)
        assertArrayEquals(expectedPixels, actualPixels)
        assertEquals(72 * 72 * 4, bitmap.allocationByteCount)
    }

    @Test fun recycledViewCanReturnToRawAndDetachWithoutLateCallbacks() {
        val app = RuntimeEnvironment.getApplication()
        val component = ComponentName(app, PaletteActivity::class.java)
        val view = ImageView(app)
        AppIcons.bind(view, component, IconSpec(2, 1, 0, Color.WHITE), 96)
        AppIcons.bind(view, component)
        drain()
        // A raw request retains the original drawable type rather than the transformed bitmap.
        assertEquals(app.packageManager.getActivityIcon(component)::class.java, view.drawable::class.java)
        AppIcons.bind(view, component, IconSpec(2, 1, 0, Color.WHITE), 80)
        AppIcons.bind(view, null)
        drain()
        assertNull(view.drawable)
        assertNull(view.tag)
    }
}
