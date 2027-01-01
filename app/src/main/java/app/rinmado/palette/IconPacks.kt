package app.rinmado.palette

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream

/** Reads resources only; a pack's application code and providers are never loaded. */
internal object IconPacks {
    const val MAX_ITEMS = 50_000
    const val MAX_XML_BYTES = 4 * 1024 * 1024
    private const val MAX_IMAGE_BYTES = 2 * 1024 * 1024
    private const val MAX_IMAGE_EDGE = 4096
    val actions = listOf("org.adw.launcher.THEMES", "com.gau.go.launcherex.theme", "com.novalauncher.THEME")
    private val packagePattern = Regex("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)+")
    private val resourcePattern = Regex("[a-z][a-z0-9_]{0,127}")
    data class Pack(val id: String, val label: String)
    data class Index(val icons: Map<String, String>)
    private data class Cached(val id: String, val version: Long, val updated: Long, val index: Index?)
    // A single selected index is retained, never a growing catalog of installed packs.
    private var cached: Cached? = null

    fun validPackage(value: String) = value.length <= 255 && packagePattern.matches(value)
    fun validResource(value: String) = resourcePattern.matches(value)
    fun validComponent(value: String): Boolean {
        if (value.length > 1024) return false
        val component = ComponentName.unflattenFromString(value) ?: return false
        return validPackage(component.packageName) &&
            Regex("[\\p{L}_$][\\p{L}\\p{N}_$]*(?:\\.[\\p{L}_$][\\p{L}\\p{N}_$]*)*").matches(component.className)
    }

    fun installed(context: Context): List<Pack> = actions.flatMap { action ->
        context.packageManager.queryIntentActivities(Intent(action), PackageManager.ResolveInfoFlags.of(0)).mapNotNull {
            val info = it.activityInfo ?: return@mapNotNull null
            if (!info.enabled || !info.applicationInfo.enabled || !validPackage(info.packageName)) null
            else Pack(info.packageName, it.loadLabel(context.packageManager).toString().take(120))
        }
    }.distinctBy { it.id }.sortedBy { it.label.lowercase() }

    @Synchronized fun index(context: Context, id: String): Index? {
        if (!validPackage(id)) return null
        return try {
            val pm = context.packageManager
            val info = pm.getPackageInfo(id, PackageManager.PackageInfoFlags.of(0))
            if (info.applicationInfo?.enabled != true) return null
            cached?.takeIf { it.id == id && it.version == info.longVersionCode && it.updated == info.lastUpdateTime }?.let { return it.index }
            val res = pm.getResourcesForApplication(id)
            val result = runCatching { readIndex(res, id) }.getOrNull()
            cached = Cached(id, info.longVersionCode, info.lastUpdateTime, result)
            result
        } catch (_: Exception) { null }
    }

    private fun readIndex(res: Resources, id: String): Index {
        for (type in listOf("xml", "raw")) {
            val resource = res.getIdentifier("appfilter", type, id)
            if (resource == 0) continue
            if (type == "xml") {
                res.openRawResource(resource).use { require(it.readNBytes(MAX_XML_BYTES + 1).size <= MAX_XML_BYTES) }
                res.getXml(resource).use { return parse(it) }
            } else res.openRawResource(resource).use { return parse(it) }
        }
        res.assets.open("appfilter.xml").use { return parse(it) }
    }

    internal fun parse(stream: InputStream): Index {
        val bytes = stream.readNBytes(MAX_XML_BYTES + 1)
        require(bytes.size <= MAX_XML_BYTES)
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(bytes.inputStream(), "UTF-8")
        return parse(parser)
    }

    internal fun parse(parser: XmlPullParser): Index {
        val result = linkedMapOf<String, String>()
        var elements = 0
        var text = 0
        while (true) {
            when (parser.nextToken()) {
                XmlPullParser.END_DOCUMENT -> return Index(result)
                XmlPullParser.DOCDECL, XmlPullParser.ENTITY_REF -> error("External declarations are not supported")
                XmlPullParser.START_TAG -> {
                    require(++elements <= MAX_ITEMS + 1 && parser.depth <= 8 && parser.attributeCount <= 12)
                    for (a in 0 until parser.attributeCount) {
                        val length = parser.getAttributeValue(a).length
                        require(length <= 2048)
                        text += length
                        require(text <= MAX_XML_BYTES)
                    }
                    if (elements == 1) require(parser.name == "resources")
                    if (parser.name != "item") continue
                    val raw = parser.getAttributeValue(null, "component") ?: continue
                    val drawable = parser.getAttributeValue(null, "drawable") ?: continue
                    if (!raw.startsWith("ComponentInfo{") || !raw.endsWith("}")) continue
                    val component = raw.removePrefix("ComponentInfo{").removeSuffix("}")
                    if (!validComponent(component) || !validResource(drawable)) continue
                    val canonical = ComponentName.unflattenFromString(component)!!.flattenToShortString()
                    // Conflicting entries have one deterministic winner, never a changed launch target.
                    result.putIfAbsent(canonical, drawable)
                }
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                    text += parser.text.length
                    require(text <= MAX_XML_BYTES)
                }
            }
        }
    }

    fun drawable(context: Context, pack: String, name: String, size: Int): Drawable? {
        if (!validPackage(pack) || !validResource(name)) return null
        return try {
            val info = context.packageManager.getApplicationInfo(pack, PackageManager.ApplicationInfoFlags.of(0))
            if (!info.enabled) return null
            val res = context.packageManager.getResourcesForApplication(info)
            val id = res.getIdentifier(name, "drawable", pack)
            if (id == 0) return null
            val value = android.util.TypedValue()
            res.getValue(id, value, true)
            if (value.string?.endsWith(".xml") == true) {
                // Only self-contained vectors: no nested drawables, bitmap indirection or animation.
                res.openRawResource(id).use { require(it.readNBytes(MAX_IMAGE_BYTES + 1).size <= MAX_IMAGE_BYTES) }
                res.getXml(id).use { xml ->
                    var nodes = 0
                    var characters = 0
                    while (xml.next() != XmlPullParser.END_DOCUMENT) {
                        if (xml.eventType != XmlPullParser.START_TAG) continue
                        require(++nodes <= 4096 && xml.depth <= 16 && xml.attributeCount <= 32)
                        require(xml.name in setOf("vector", "path", "group", "clip-path"))
                        for (a in 0 until xml.attributeCount) {
                            val attr = xml.getAttributeValue(a)
                            characters += attr.length
                            require(characters <= MAX_IMAGE_BYTES)
                            require(attr.length <= 65_536 && !attr.startsWith("@") && !attr.startsWith("?"))
                        }
                    }
                }
                res.getDrawable(id, null).also {
                    require(it.intrinsicWidth in 1..MAX_IMAGE_EDGE && it.intrinsicHeight in 1..MAX_IMAGE_EDGE)
                }
            } else {
                val bytes = res.openRawResource(id).use { it.readNBytes(MAX_IMAGE_BYTES + 1) }
                require(bytes.size <= MAX_IMAGE_BYTES)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                require(bounds.outWidth in 1..MAX_IMAGE_EDGE && bounds.outHeight in 1..MAX_IMAGE_EDGE)
                val options = BitmapFactory.Options().apply {
                    inScaled = false
                    inSampleSize = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > size.coerceIn(1, 512) * 2) inSampleSize *= 2
                }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.let { BitmapDrawable(context.resources, it) }
            }
        } catch (_: Exception) { null }
    }
}
