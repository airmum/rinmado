package app.rinmado.palette.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.rinmado.palette.ui.theme.*

/** The role describes what a surface does, not a particular palette or key shape. */
internal enum class SurfaceRole { Content, Group, Floating, Selected, Decision }
internal enum class ActionRole { Primary, Secondary, Quiet, Destructive, ConfirmDestructive }

@Composable
private fun surfaceColor(role: SurfaceRole): Color = with(MaterialTheme.colorScheme) {
    when (role) {
        SurfaceRole.Content -> surface
        SurfaceRole.Group -> surfaceContainerLow
        SurfaceRole.Floating -> surfaceContainerHigh
        SurfaceRole.Selected, SurfaceRole.Decision -> secondaryContainer
    }
}

@Composable
private fun surfaceOutline(role: SurfaceRole): Color? = when (role) {
    SurfaceRole.Selected -> MaterialTheme.colorScheme.primary
    SurfaceRole.Decision -> decisionColors().container
    else -> null
}

@Composable
internal fun Modifier.componentFace(
    role: SurfaceRole,
    shape: Shape = MaterialTheme.shapes.medium,
    transparent: Boolean = false,
): Modifier {
    if (transparent) return this
    val outline = surfaceOutline(role)
    return clip(shape).background(surfaceColor(role)).then(
        if (outline != null) Modifier.border(Size.outline, outline, shape) else Modifier,
    )
}

@Composable
internal fun ComponentPanel(
    modifier: Modifier = Modifier,
    role: SurfaceRole = SurfaceRole.Group,
    shape: Shape = MaterialTheme.shapes.medium,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val border = surfaceOutline(role)?.let { BorderStroke(Size.outline, it) }
    val color = surfaceColor(role)
    val ink = if (role == SurfaceRole.Selected || role == SurfaceRole.Decision)
        MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
    if (onClick == null) {
        Surface(modifier = modifier, color = color, shape = shape, contentColor = ink, border = border, content = content)
    } else {
        Surface(onClick = onClick, modifier = modifier, color = color, shape = shape,
            contentColor = ink, border = border, content = content)
    }
}

/** A quiet information band while idle, and the same boundary while typing. */
@Composable
internal fun CommandBand(clear: Boolean, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val shape = if (LocalHomeStyle.current.band == BandStyle.Pill) CircleShape else MaterialTheme.shapes.medium
    val rim = MaterialTheme.colorScheme.outlineVariant
    Box(modifier.fillMaxWidth().padding(horizontal = Space.xxs, vertical = Space.xxs)
        .then(if (clear) Modifier else Modifier.componentFace(SurfaceRole.Content, shape).border(Size.outline, rim, shape)),
        content = content)
}

/** Consistent meaning, size, and contrast for explicit actions in every flow. */
@Composable
internal fun ComponentAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    role: ActionRole = ActionRole.Quiet,
    enabled: Boolean = true,
) {
    val target = modifier.heightIn(min = Size.touch).widthIn(min = Size.touch)
    val shape = MaterialTheme.shapes.small
    val colors = MaterialTheme.colorScheme
    when (role) {
        ActionRole.Primary -> Button(onClick, target, enabled, shape = shape, elevation = null) { Text(label) }
        ActionRole.Secondary -> FilledTonalButton(onClick, target, enabled, shape = shape, elevation = null) { Text(label) }
        ActionRole.Quiet -> TextButton(onClick, target, enabled, shape = shape) { Text(label) }
        ActionRole.Destructive -> TextButton(onClick, target, enabled, shape = shape,
            colors = ButtonDefaults.textButtonColors(contentColor = colors.error)) { Text(label) }
        ActionRole.ConfirmDestructive -> Button(onClick, target, enabled, shape = shape, elevation = null,
            colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError)) { Text(label) }
    }
}

@Composable
internal fun ComponentIconAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    IconButton(onClick = onClick, modifier = modifier.size(Size.touch).semantics { contentDescription = label },
        enabled = enabled, content = content)
}
