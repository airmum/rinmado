package app.rinmado.palette

import android.graphics.Bitmap
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.Drawable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IconCacheTest {
    @Test fun bitmapCostUsesAllocationAndSharedLayersCountOnce() {
        val res = RuntimeEnvironment.getApplication().resources
        val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val image = BitmapDrawable(res, bitmap)
        val sameImage = BitmapDrawable(res, bitmap)
        assertEquals(bitmap.allocationByteCount, AppIcons.cacheCost(image))
        assertEquals(bitmap.allocationByteCount, AppIcons.cacheCost(LayerDrawable(arrayOf<Drawable>(image, sameImage))))
        val separate = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val adaptive = AdaptiveIconDrawable(image, BitmapDrawable(res, separate))
        assertEquals(bitmap.allocationByteCount + separate.allocationByteCount, AppIcons.cacheCost(adaptive))
        assertTrue(AppIcons.cacheCost(ColorDrawable(android.graphics.Color.BLUE)).toLong() * 61 > AppIcons.CACHE_BYTES)
    }
}
