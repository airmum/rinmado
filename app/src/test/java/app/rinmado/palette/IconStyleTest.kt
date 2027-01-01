package app.rinmado.palette

import android.content.ComponentName
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import app.rinmado.palette.ui.theme.Paper
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IconStyleTest {
    private val component = ComponentName("sample.app", "sample.app.Main")
    @Test fun defaultsAndOriginalExceptionKeepTheRawPath() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("icons-default", Context.MODE_PRIVATE)
        assertNull(IconStyle.read(prefs, Paper).spec(component))
        val custom = IconStyle(color = 1, shape = 1, pack = "sample.pack")
        assertNotNull(custom.spec(component))
        assertNull(custom.change(component, "original").spec(component))
        assertEquals(custom.spec(component), custom.change(component, "original").change(component, null).spec(component))
    }

    @Test fun renderClonesTheDrawableAndRetainsGrayscaleLuminance() {
        val source = ColorDrawable(Color.RED).apply { bounds = Rect(7, 8, 11, 12) }
        val originalBounds = Rect(source.bounds)
        val gray = IconSpec(2, 0, Color.BLACK, Color.WHITE).render(source, 80)
        val pixel = gray.getPixel(40, 40)
        assertEquals(Color.red(pixel), Color.green(pixel))
        assertEquals(Color.green(pixel), Color.blue(pixel))
        assertTrue(Color.red(pixel) in 1..254)
        assertEquals(originalBounds, source.bounds)
        val fallback = IconSpec(1, 0, Color.BLACK, Color.WHITE).render(source, 80)
        assertEquals(pixel, fallback.getPixel(40, 40))
    }

    @Test fun customMasksAndMonochromeHaveStableAlphaAndColor() {
        val adaptive = AdaptiveIconDrawable(ColorDrawable(Color.BLUE), ColorDrawable(Color.RED), ColorDrawable(Color.BLACK))
        val bitmap = IconSpec(1, 1, Color.GREEN, Color.WHITE).render(adaptive, 96)
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(0, 0))
        assertEquals(Color.GREEN, bitmap.getPixel(48, 48))
        // Tinting the clone must not change the original monochrome layer.
        assertNull(adaptive.monochrome!!.colorFilter)
        val legacy = ColorDrawable(Color.RED)
        assertEquals(Color.TRANSPARENT, IconSpec(0, 2, Color.BLACK, Color.WHITE).render(legacy, 96).getPixel(0, 0))
        assertEquals(Color.RED, IconSpec(0, 3, Color.BLACK, Color.WHITE).render(legacy, 96).getPixel(0, 0))
    }

    @Test fun invalidSizeCannotAllocateAndMissingPackFallsBack() {
        for (size in listOf(0, -1, 513, Int.MAX_VALUE)) {
            assertTrue(runCatching { IconSpec(0, 1, 0, 0).render(ColorDrawable(), size) }.isFailure)
        }
        val app = RuntimeEnvironment.getApplication()
        val target = ComponentName(app, PaletteActivity::class.java)
        val icon = IconSpec(0, 0, 0, 0, "not.installed.pack").source(app, target, 96)
        assertNotNull(icon)
        assertNull(IconPacks.index(app, "not.installed.pack"))
        assertNull(IconPacks.drawable(app, "not.installed.pack", "icon", 96))
    }

    @Test fun backupReferencesAreStrictAndCanonical() {
        val valid = JSONArray(listOf("sample.app/.Main=original", "another.app/.Main=sample.pack:ic_photo"))
        assertEquals(2, IconStyle.checkedOverrides(valid).size)
        for (row in listOf("sample.app/sample.app.Main=original", "sample.app/.Main=../image", "sample.app/.Main=sample.pack:../icon", "sample.app/.Main=sample.pack:Icon", "sample.app/.Main=original=extra")) {
            assertTrue(row, runCatching { IconStyle.checkedOverrides(JSONArray(listOf(row))) }.isFailure)
        }
        assertTrue(runCatching { IconStyle.checkedOverrides(JSONArray(listOf("sample.app/.Main=original", "sample.app/.Main=sample.pack:icon"))) }.isFailure)
        assertTrue(runCatching { IconStyle.checkedPack("../bad") }.isFailure)
        assertEquals("", IconStyle.checkedPack(""))
    }
}
