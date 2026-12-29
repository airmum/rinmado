package app.rinmado.palette

import android.content.Intent
import android.os.Looper
import androidx.compose.ui.text.input.TextFieldValue
import app.rinmado.palette.DeviceIndex.Entry
import app.rinmado.palette.DeviceIndex.Kind
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReviewRegressionTest {
    private val hit = Entry("b", "Camera", "", Kind.APP, null, null)
    private val hits = listOf(Entry("a", "Calendar", "", Kind.APP, null, null), hit)
    private fun waitForResults(vm: HomeViewModel) {
        repeat(800) {
            shadowOf(Looper.getMainLooper()).idle()
            if (!vm.state.value.busy) return
            Thread.sleep(5)
        }
        fail("search timed out")
    }
    private fun model(failLoad: Boolean): HomeViewModel {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("review", 0)
        prefs.edit().clear().apply()
        if (failLoad) prefs.edit().putString("habitMode", "invalid").apply()
        return HomeViewModel(Finder { hits }).apply {
            bind(Catalog(context, prefs))
            publish(begin(TextFieldValue("c")), hits)
            select(1)
        }
    }

    @Test fun enterSurvivesSlowSearchOnceAndTimeoutAsksForRetry() {
        val vm = HomeViewModel()
        var count = 0
        fun wait(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, java.util.concurrent.TimeUnit.MILLISECONDS)
        val first = vm.begin(TextFieldValue("c"))
        vm.enter { count++ }
        wait(250)
        vm.enter { count++ }
        vm.publish(first, hits)
        assertEquals(1, count)
        val second = vm.begin(TextFieldValue("ca"))
        vm.enter { count++ }
        wait(810)
        vm.publish(second, hits)
        assertEquals(1, count)
        assertTrue(vm.state.value.retryEnter)
        vm.enter { count++ }
        assertEquals(2, count)
    }

    @Test fun webRejectsQueryThatChangedAfterSelectingSearchProvider() {
        val c = Robolectric.buildActivity(PaletteActivity::class.java).setup()
        try {
            val a = c.get()
            a.home.begin(TextFieldValue("changed"))
            a.web("original", java.net.URI.create("https://example.org/"))
            assertNull(shadowOf(a).nextStartedActivity)
            assertNotNull(a.message)
        } finally { c.pause().stop().destroy() }
    }

    @Test fun failedProviderCannotPublishHalfOfItsRows() {
        val rows = mutableListOf(hit)
        assertFalse(Catalog.readSource(rows) {
            it.add(hits.first())
            throw SecurityException("permission revoked")
        })
        assertEquals(listOf(hit), rows)
        assertTrue(Catalog.readSource(rows) { it.add(hits.first()) })
        assertEquals(2, rows.size)
    }

    @Test fun idleTickDefersFolderReadUntilSearch() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("folder-test", 0)
        prefs.edit().clear().putString("folder", "content://missing/not-a-tree").apply()
        val catalog = Catalog(app, prefs)
        assertFalse(catalog.load(true).unavailable())
        assertTrue(catalog.find("rinmado").any { it.icon()?.packageName == app.packageName })
        assertTrue(catalog.incomplete())
        prefs.edit().remove("folder").apply()
        assertFalse(catalog.load().unavailable())
    }

    @Test fun successfulResultCanOpenAfterCatalogFailure() {
        val vm = model(true)
        vm.reload()
        waitForResults(vm)
        assertEquals(hits, vm.state.value.hits)
        var opened = false
        vm.enter { opened = it != null }
        assertTrue(opened)
    }

    @Test fun refreshKeepsVisibleSelection() {
        val vm = model(false)
        vm.reload()
        assertEquals(hit, vm.state.value.selected)
        waitForResults(vm)
        assertEquals(hit, vm.state.value.selected)
    }

    @Test fun repeatedExternalLaunchIsIgnoredUntilResume() {
        val controller = Robolectric.buildActivity(PaletteActivity::class.java).setup()
        try {
            val a = controller.get()
            val intent = Intent(android.provider.Settings.ACTION_SETTINGS)
            assertTrue(a.launch(intent))
            assertFalse(a.launch(intent))
            controller.pause().resume()
            assertTrue(a.launch(intent))
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun onlySettledLocalMatchesAndCompleteMissesCanSubmit() {
        val ready = HomeState(TextFieldValue("ca"), hits)
        assertTrue(ready.canSubmit)
        assertFalse(ready.copy(busy = true).canSubmit)
        assertFalse(ready.copy(failure = "error").canSubmit)
        assertFalse(ready.copy(value = TextFieldValue("ca", composition = androidx.compose.ui.text.TextRange(0, 2))).canSubmit)
        val partial = ready.copy(catalogWarning = "partial")
        assertTrue(partial.canSubmit)
        assertFalse(partial.copy(hits = emptyList()).canSubmit)
        assertTrue(ready.copy(hits = emptyList()).completeMiss)
    }

    @Test fun noWebDialogWithoutSitesOrValidLink() {
        val controller = Robolectric.buildActivity(PaletteActivity::class.java).setup()
        try {
            val a = controller.get()
            a.prefs.edit().putString("sites", "").apply()
            a.home.publish(a.home.begin(TextFieldValue("sample")), emptyList())
            a.enter()
            assertNull(a.overlay)
            a.home.publish(a.home.begin(TextFieldValue("https://example.org")), emptyList())
            a.enter()
            assertEquals(Overlay.Web, a.overlay)
            assertNull(shadowOf(a).nextStartedActivity)
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun noMatchEnterUsesFirstConfiguredProviderExactlyOnce() {
        val controller = Robolectric.buildActivity(PaletteActivity::class.java).setup()
        try {
            val a = controller.get()
            a.prefs.edit().putString("sites", "6,0,2").apply()
            val query = "sample & 日本語"
            a.home.publish(a.home.begin(TextFieldValue(query)), emptyList())
            a.presentWebProvider(a.home.state.value, 6)
            a.enter()
            assertNull(a.overlay)
            val launched = checkNotNull(shadowOf(a).nextStartedActivity)
            assertEquals(Intent.ACTION_VIEW, launched.action)
            assertEquals(Destinations.all[6].link(query), launched.dataString)
            a.enter()
            assertNull(shadowOf(a).nextStartedActivity)
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun earlyEnterOffersChooserIfTheLocalSearchLaterFindsNothing() {
        val controller = Robolectric.buildActivity(PaletteActivity::class.java).setup()
        try {
            val a = controller.get()
            a.prefs.edit().putString("sites", "2,0").apply()
            val generation = a.home.begin(TextFieldValue("sample"))
            a.enter()
            assertNull(shadowOf(a).nextStartedActivity)
            a.home.publish(generation, emptyList())
            assertEquals(Overlay.Web, a.overlay)
            assertNull(shadowOf(a).nextStartedActivity)
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun noAutomaticWebSearchBeforeProviderIsShownOrAfterReordering() {
        val controller = Robolectric.buildActivity(PaletteActivity::class.java).setup()
        try {
            val a = controller.get()
            a.prefs.edit().putString("sites", "6,0").apply()
            a.home.publish(a.home.begin(TextFieldValue("sample")), emptyList())
            a.enter()
            assertEquals(Overlay.Web, a.overlay)
            assertNull(shadowOf(a).nextStartedActivity)
            a.overlay = null
            a.presentWebProvider(a.home.state.value, 6)
            a.prefs.edit().putString("sites", "0,6").apply()
            a.enter()
            assertEquals(Overlay.Web, a.overlay)
            assertNull(shadowOf(a).nextStartedActivity)
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun linkInputStillRequiresExplicitChoice() {
        val controller = Robolectric.buildActivity(PaletteActivity::class.java).setup()
        try {
            val a = controller.get()
            a.prefs.edit().putString("sites", "0").apply()
            for (query in listOf("https://example.org/reset?token=sample", "https://user@example.org",
                "otpauth://test?secret=sample", "mailto:fixture@example.org")) {
                a.overlay = null
                a.home.publish(a.home.begin(TextFieldValue(query)), emptyList())
                a.presentWebProvider(a.home.state.value, 0)
                a.enter()
                assertEquals(Overlay.Web, a.overlay)
                assertNull(shadowOf(a).nextStartedActivity)
            }
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun uncommittedOrChangedSearchDoesNotLaunchFirstWebProvider() {
        val controller = Robolectric.buildActivity(PaletteActivity::class.java).setup()
        try {
            val a = controller.get()
            a.prefs.edit().putString("sites", "0").apply()
            a.home.publish(a.home.begin(TextFieldValue("sample", composition = androidx.compose.ui.text.TextRange(0, 6))), emptyList())
            a.enter()
            assertNull(shadowOf(a).nextStartedActivity)
            val old = a.home.begin(TextFieldValue("sample"))
            a.enter()
            a.home.begin(TextFieldValue("new query"))
            a.home.publish(old, emptyList())
            assertNull(a.overlay)
            assertNull(shadowOf(a).nextStartedActivity)
        } finally { controller.pause().stop().destroy() }
    }
}
