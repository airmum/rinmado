package app.rinmado.palette

import android.Manifest
import android.os.Looper
import android.net.Uri
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@Config(sdk = [34])
@RunWith(RobolectricTestRunner::class)
class CatalogRefreshTest {
    private open class Provider : android.content.ContentProvider() {
        var calls = 0
        var name = "kaigo"
        var key = "old"
        var fail = false
        override fun onCreate() = true
        override fun getType(uri: Uri): String? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = error("unexpected")
        override fun insert(uri: Uri, values: android.content.ContentValues?) = error("unexpected")
        override fun update(uri: Uri, values: android.content.ContentValues?, selection: String?, args: Array<out String>?) = error("unexpected")
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): android.database.Cursor? {
            calls++
            if (fail) throw SecurityException()
            return android.database.MatrixCursor(requireNotNull(projection)).apply {
                if (uri.authority == "fixture") addRow(arrayOf<Any>("doc", "$name.pdf", "application/pdf"))
                else addRow(arrayOf<Any>(1L, key, "Kato", name))
            }
        }
    }

    @Test fun disablingCalendarDuringProviderReadDropsAgendaAndEventHits() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR, Manifest.permission.READ_CONTACTS)
        val prefs = app.getSharedPreferences("calendar-refresh", 0)
        val events = object : Provider() {
            override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?) =
                android.database.MatrixCursor(requireNotNull(projection)).apply {
                    addRow(arrayOf<Any>(37L, "fixtureevent", System.currentTimeMillis() + 60000, 0))
                }
        }
        val contacts = object : Provider() {
            override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): android.database.Cursor? {
                prefs.edit().putBoolean("events", false).commit()
                return super.query(uri, projection, selection, args, order)
            }
        }
        events.attachInfo(app, null)
        contacts.attachInfo(app, null)
        ShadowContentResolver.registerProviderInternal("com.android.calendar", events)
        ShadowContentResolver.registerProviderInternal("com.android.contacts", contacts)
        prefs.edit().clear().putBoolean("events", true).putBoolean("contacts", true).commit()
        val catalog = Catalog(app, prefs)
        check(catalog.load(true).event()?.id() == "event:37")
        check(catalog.find("fixtureevent").none { it.kind() == DeviceIndex.Kind.EVENT })
        prefs.edit().putBoolean("events", true).commit()
        check(catalog.load().event() == null)
    }

    @Test fun refreshRebindsActionsAndDropsUnavailableProviders() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        val people = Provider()
        val files = Provider()
        people.attachInfo(app, null)
        files.attachInfo(app, null)
        ShadowContentResolver.registerProviderInternal("com.android.contacts", people)
        ShadowContentResolver.registerProviderInternal("fixture", files)
        val tree = Uri.parse("content://fixture/tree/root")
        app.contentResolver.takePersistableUriPermission(tree, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val prefs = app.getSharedPreferences("refresh", 0)
        prefs.edit().clear().putBoolean("contacts", true).putString("folder", "content://fixture/tree/root").apply()
        val catalog = Catalog(app, prefs)
        catalog.load()
        val old = catalog.find("kato").first { it.id() == "contact:1" }.action().data
        people.key = "new"
        files.name = "updated"
        repeat(2) { catalog.load(true) }
        check(people.calls == 1 && files.calls == 1)
        check(catalog.find("kato").first { it.id() == "contact:1" }.action().data != old)
        check(catalog.find("updated").any { it.id() == "file:doc" })
        check(people.calls == 2 && files.calls == 2)
        shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
        check(catalog.find("kato").none { it.id() == "contact:1" })
        files.fail = true
        catalog.load(true)
        check(catalog.find("updated").none { it.id() == "file:doc" } && catalog.incomplete())
        files.fail = false
        catalog.load()
        check(catalog.find("updated").any { it.id() == "file:doc" })
        app.contentResolver.releasePersistableUriPermission(tree, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val reads = files.calls
        check(catalog.find("updated").none { it.id() == "file:doc" } && files.calls == reads)
        prefs.edit().remove("folder").apply()
        catalog.load()
        check(catalog.find("updated").none { it.id() == "file:doc" })
    }

    @Test fun resumeAndImmediateEnter() = exercise(false, false)
    @Test fun afterClockTickAndRapidTyping() = exercise(true, false)
    @Test fun clearingDuringSearchDiscardsEnter() = exercise(true, true)

    @Test fun newerReloadInterruptsObsoleteProviderRead() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        val started = CountDownLatch(1)
        val interrupted = CountDownLatch(1)
        val release = CountDownLatch(1)
        val people = object : Provider() {
            override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): android.database.Cursor? {
                if (started.count > 0) {
                    started.countDown()
                    try { release.await(5, TimeUnit.SECONDS) }
                    catch (_: InterruptedException) {
                        interrupted.countDown()
                        Thread.currentThread().interrupt()
                    }
                }
                return super.query(uri, projection, selection, args, order)
            }
        }
        people.attachInfo(app, null)
        ShadowContentResolver.registerProviderInternal("com.android.contacts", people)
        val prefs = app.getSharedPreferences("reload-cancel", 0)
        prefs.edit().clear().putBoolean("contacts", true).commit()
        val store = ViewModelStore()
        val vm = ViewModelProvider.create(store, ViewModelProvider.NewInstanceFactory())[HomeViewModel::class]
        val looper = shadowOf(Looper.getMainLooper())
        try {
            vm.bind(Catalog(app, prefs))
            vm.reload()
            check(started.await(5, TimeUnit.SECONDS))
            vm.reload()
            check(interrupted.await(5, TimeUnit.SECONDS))
            vm.type("kato")
            for (i in 0..999) {
                looper.idle()
                if (!vm.state.value.busy) break
                Thread.sleep(4)
            }
            check(vm.state.value.ready && vm.state.value.hits.any { it.id() == "contact:1" })
        } finally {
            release.countDown()
            store.clear()
        }
    }

    private fun exercise(tick: Boolean, cancel: Boolean) {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        val started = CountDownLatch(1)
        val resume = CountDownLatch(1)
        var attempts = 0
        val people = object : Provider() {
            override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): android.database.Cursor? {
                attempts++
                if (started.count > 0) {
                    started.countDown()
                    try { check(resume.await(5, TimeUnit.SECONDS)) }
                    catch (e: InterruptedException) { Thread.currentThread().interrupt() }
                }
                return super.query(uri, projection, selection, args, order)
            }
        }
        val files = Provider()
        people.attachInfo(app, null)
        files.attachInfo(app, null)
        ShadowContentResolver.registerProviderInternal("com.android.contacts", people)
        ShadowContentResolver.registerProviderInternal("fixture", files)
        val tree = Uri.parse("content://fixture/tree/root")
        app.contentResolver.takePersistableUriPermission(tree, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val prefs = app.getSharedPreferences("interaction", 0)
        prefs.edit().clear().putBoolean("contacts", true).putString("folder", "content://fixture/tree/root").apply()
        val store = ViewModelStore()
        val vm = ViewModelProvider.create(store, ViewModelProvider.NewInstanceFactory())[HomeViewModel::class]
        val looper = shadowOf(Looper.getMainLooper())
        try {
            people.name = "katou"
            vm.bind(Catalog(app, prefs))
            vm.reload(clockTick = tick)
            vm.type("k")
            check(started.await(5, TimeUnit.SECONDS))
            // The optional provider is still blocked, but the home catalog and input are ready.
            looper.idle()
            check(vm.apps.value != null)
            check(vm.state.value.busy && vm.state.value.value.text == "k")
            check(!vm.state.value.canSubmit)
            val opened = mutableListOf<String?>()
            vm.enter { error("stale enter") }
            vm.type("a")
            if (cancel) {
                vm.enter { error("cancelled enter") }
                vm.reset()
                vm.type("kaigo")
            }
            repeat(2) { vm.enter { opened.add(it?.id()) } }
            resume.countDown()
            for (i in 0..999) {
                looper.idle()
                if (!vm.state.value.busy) break
                Thread.sleep(4)
            }
            val s = vm.state.value
            check(s.value.text == if (cancel) "kaigo" else "ka")
            check(s.ready && s.catalogWarning == null && s.selected != null && s.hits.isNotEmpty())
            check(opened == listOf(s.selected?.id())) { "wrong launch $opened" }
            if (!cancel) check(attempts == 1 && files.calls == 1)
            if (cancel) check(opened.single()!!.startsWith("file:"))
        } finally {
            resume.countDown()
            store.clear()
        }
    }
}
