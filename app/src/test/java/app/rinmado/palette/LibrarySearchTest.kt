package app.rinmado.palette

import app.rinmado.palette.DeviceIndex.Entry
import app.rinmado.palette.DeviceIndex.Kind
import org.junit.Test

class LibrarySearchTest {
    private fun entry(id: String, title: String, alias: String = "") =
        Entry("fixture:$id", title, alias, Kind.APP, null, null)

    @Test fun exactNameThenUsageAndStableOrder() {
        val exact = entry("a", "Camera")
        val alias = entry("b", "写真", "camera")
        val longer = entry("c", "Camera editor")
        val other = entry("d", "Camera notes")
        val search = LibrarySearch(listOf(alias, longer, exact, other))
        val counts = mapOf(alias.id() to 9, longer.id() to 3, other.id() to 3)
        check(search.filter(Match.normalized("CAMERA"), counts) == listOf(exact, alias, longer, other))
        check(search.filter(Match.normalized("camera"), emptyMap()) == listOf(exact, alias, longer, other))
        check(search.filter(Match.normalized("EDITOR"), counts) == listOf(longer))
        check(search.filter(Match.normalized("no match"), counts).isEmpty())
    }
}
