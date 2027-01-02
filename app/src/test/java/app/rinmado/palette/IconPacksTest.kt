package app.rinmado.palette

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IconPacksTest {
    private fun parse(xml: String) = IconPacks.parse(xml.byteInputStream()).icons

    @Test fun compatibleShortAndFullComponentsNormalizeWithoutChangingLaunchIds() {
        val map = parse("""<?xml version="1.0"?><resources>
            <item component="ComponentInfo{sample.app/.Main}" drawable="first_icon" />
            <item component="ComponentInfo{another.app/another.app.Main}" drawable="another_icon" />
            <item component="ComponentInfo{sample.app/sample.app.Main}" drawable="conflicting_icon" />
            <calendar component="ComponentInfo{calendar.app/.Main}" prefix="day_" />
            <item component="ComponentInfo{bad.app/.Main}" drawable="../image" />
            <item component="ComponentInfo{broken}" drawable="icon" />
            </resources>""")
        assertEquals(mapOf("sample.app/.Main" to "first_icon", "another.app/.Main" to "another_icon"), map)
    }

    @Test fun malformedXmlAndExternalDeclarationsAreRejected() {
        val fixtures = listOf("<resources><item", "<other/>",
            """<!DOCTYPE resources [<!ENTITY local SYSTEM "file:///private/secret">]><resources>&local;</resources>""",
            "<resources>" + "<group>".repeat(9) + "</group>".repeat(9) + "</resources>")
        fixtures.forEach { assertTrue(runCatching { parse(it) }.isFailure) }
    }

    @Test fun realisticLargeMapIsAcceptedAndLimitsAreEnforced() {
        val large = buildString {
            append("<resources>")
            repeat(12_000) { append("<item component=\"ComponentInfo{pack.app/.A$it}\" drawable=\"icon_$it\"/>") }
            append("</resources>")
        }
        assertEquals(12_000, parse(large).size)
        assertTrue(runCatching { parse("<resources>" + "<item/>".repeat(IconPacks.MAX_ITEMS + 1) + "</resources>") }.isFailure)
        assertTrue(runCatching { parse("<resources>" + " ".repeat(IconPacks.MAX_XML_BYTES) + "</resources>") }.isFailure)
        assertTrue(runCatching { parse("<resources><item component=\"${"a".repeat(2049)}\"/></resources>") }.isFailure)
    }
}
