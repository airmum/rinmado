package app.rinmado.palette

import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import app.rinmado.palette.ui.theme.*
import android.content.SharedPreferences
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import androidx.compose.runtime.*
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import org.json.JSONArray

internal val LocalIconStyle = compositionLocalOf { IconStyle() }

@Composable
internal fun currentIconStyle(prefs: SharedPreferences, revision: Int): IconStyle {
    val colors = MaterialTheme.colorScheme
    val generation = IconStyle.generation.intValue
    return remember(revision, generation, colors, prefs) { IconStyle.read(prefs, colors) }
}

internal data class IconStyle(
    val color: Int = 0, val shape: Int = 0,
    val pack: String = "",
    val overrides: Map<String, String> = emptyMap(),
    val ink: Int = 0, val paper: Int = 0,
    val epoch: Int = generation.intValue,
) {
    fun spec(component: ComponentName): IconSpec? {
        val override = overrides[component.flattenToShortString()]
        if (override == "original" || color == 0 && shape == 0 && pack.isEmpty() && override == null) return null
        return IconSpec(color, shape, ink, paper, pack, override.orEmpty())
    }

    fun change(component: ComponentName, choice: String?): IconStyle {
        val id = component.flattenToShortString()
        return copy(overrides = if (choice == null) overrides - id else overrides + (id to choice))
    }

    fun save(activity: PaletteActivity) {
        if (overrides.size > MAX_OVERRIDES) {
            activity.say("個別設定は最大 $MAX_OVERRIDES 件です。全体に合わせると枠が空きます")
            return
        }
        activity.prefs.edit {
            putInt("iconColor", color)
            putInt("iconShape", shape)
            putString("iconPack", pack)
            putStringSet("iconOverrides", overrides.mapTo(mutableSetOf()) { (id, value) -> "$id=$value" })
        }
        AppIcons.invalidate()
        RecommendedWidget.refresh(activity)
        activity.changed()
    }

    companion object {
        val generation = mutableIntStateOf(0)
        private const val MAX_OVERRIDES = 500
        fun checkedPack(value: Any): String {
            require(value is String && (value.isEmpty() || IconPacks.validPackage(value)))
            return value
        }

        fun checkedOverrides(value: Any): Set<String> {
            require(value is JSONArray && value.length() <= MAX_OVERRIDES)
            val ids = mutableSetOf<String>()
            return (0 until value.length()).mapTo(mutableSetOf()) {
                val row = value[it] as String
                val id = row.substringBefore('=')
                require(IconPacks.validComponent(id) &&
                    ComponentName.unflattenFromString(id)?.flattenToShortString() == id && ids.add(id))
                val choice = row.substringAfter('=', "")
                require(choice == "original" || choice.count { c -> c == ':' } == 1 &&
                    IconPacks.validPackage(choice.substringBefore(':')) && IconPacks.validResource(choice.substringAfter(':')))
                row
            }
        }

        fun read(prefs: SharedPreferences, colors: ColorScheme): IconStyle = IconStyle(
            color = prefs.getInt("iconColor", 0).coerceIn(0, 2),
            shape = prefs.getInt("iconShape", 0).coerceIn(0, 3),
            pack = prefs.getString("iconPack", "").orEmpty().takeIf { it.isEmpty() || IconPacks.validPackage(it) }.orEmpty(),
            overrides = runCatching { checkedOverrides(JSONArray(prefs.getStringSet("iconOverrides", null).orEmpty().toList())) }
                .getOrDefault(emptySet()).associate { it.substringBefore('=') to it.substringAfter('=') },
            ink = colors.onPrimaryContainer.toArgb(), paper = colors.primaryContainer.toArgb(),
        )

        @JvmStatic fun forWidget(context: Context, prefs: SharedPreferences): IconStyle {
            val dark = when (prefs.getInt("theme", 1)) {
                1 -> false
                2 -> true
                else -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            }
            return read(prefs, paletteScheme(context, Palette.from(prefs.getInt("palette", 2)), dark))
        }

    }
}

/** Only a non-default request rasterizes. Never mutate the package manager's shared state. */
internal data class IconSpec(val color: Int, val shape: Int, val ink: Int, val paper: Int,
    val pack: String = "", val override: String = "") {
    fun source(context: Context, component: ComponentName, size: Int): Drawable {
        val selectedPack = if (override.isEmpty()) pack else override.substringBefore(':')
        val name = if (override.isEmpty()) IconPacks.index(context, selectedPack)?.icons?.get(component.flattenToShortString())
            else override.substringAfter(':')
        return name?.let { IconPacks.drawable(context, selectedPack, it, size) }
            ?: context.packageManager.getActivityIcon(component)
    }
    fun render(source: Drawable, size: Int): Bitmap {
        require(size in 1..512)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val safeSource = source.constantState?.newDrawable()?.mutate() ?: source.mutate()
        val adaptive = safeSource as? AdaptiveIconDrawable
        val mono = if (color == 1) adaptive?.monochrome else null
        val gray = color == 2 || color == 1 && mono == null
        val layer = if (gray) canvas.saveLayer(null, Paint().apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }) else 0
        val icon = if (mono != null) AdaptiveIconDrawable(ColorDrawable(paper), mono.mutate().apply { setTint(ink) }) else safeSource
        val edge = size.toFloat()
        if (shape == 0) {
            val width = if (icon is AdaptiveIconDrawable) size else icon.intrinsicWidth.coerceAtLeast(1)
            val height = if (icon is AdaptiveIconDrawable) size else icon.intrinsicHeight.coerceAtLeast(1)
            val scale = edge / maxOf(width, height)
            val x = ((edge - width * scale) / 2).toInt()
            val y = ((edge - height * scale) / 2).toInt()
            icon.setBounds(x, y, size - x, size - y)
            icon.draw(canvas)
        } else {
            if (icon is AdaptiveIconDrawable) {
                // Match the platform's overscan while using only our final mask.
                val inset = (size * AdaptiveIconDrawable.getExtraInsetFraction()).toInt()
                for (part in listOfNotNull(icon.background, icon.foreground)) {
                    part.setBounds(-inset, -inset, size + inset, size + inset)
                    part.draw(canvas)
                }
            } else {
                // Fit even the corners of an opaque legacy bitmap inside the new shape.
                canvas.drawColor(paper)
                val box = edge * when (shape) { 1 -> .70f; 2 -> .86f; else -> 1f }
                val w = icon.intrinsicWidth.coerceAtLeast(1)
                val h = icon.intrinsicHeight.coerceAtLeast(1)
                val ratio = box / maxOf(w, h)
                val x = ((edge - w * ratio) / 2).toInt()
                val y = ((edge - h * ratio) / 2).toInt()
                icon.setBounds(x, y, size - x, size - y)
                icon.draw(canvas)
            }
            if (shape != 3) {
                val radius = if (shape == 1) edge / 2 else edge * .22f
                val mask = Path().apply {
                    addRoundRect(0f, 0f, edge, edge, radius, radius, Path.Direction.CW)
                    fillType = Path.FillType.INVERSE_EVEN_ODD
                }
                canvas.drawPath(mask, Paint(Paint.ANTI_ALIAS_FLAG).apply { blendMode = BlendMode.CLEAR })
            }
        }
        if (gray) canvas.restoreToCount(layer)
        return bitmap
    }
}
