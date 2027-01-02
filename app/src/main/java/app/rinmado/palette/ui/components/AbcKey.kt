/**
 * 判断: 押下の面はタッチ領域の内側だけに描き、隣のキーとのタッチ境界を共有する。
 * 判断: フォント拡大時は最小行高を超えて伸ばし、Fn の読みとアイコンを切らない。
 * 判断: Fn の割り当て名は読み上げにも含め、アイコンは呼び出し元から受け取る。
 * 判断: リピートは長押し成立後のみ開始し、Release/Cancel・無効化・離脱でキャンセルする。
 */
package app.rinmado.palette.ui.components

import app.rinmado.palette.ui.theme.LocalClearWallpaper
import android.content.res.Configuration
import app.rinmado.palette.ui.theme.LocalHomeStyle
import app.rinmado.palette.ui.theme.KeyStyle
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Shadow
import app.rinmado.palette.ui.theme.SignalDarkKey
import app.rinmado.palette.ui.theme.SignalDarkFunction
import app.rinmado.palette.ui.theme.decisionColors
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import app.rinmado.palette.ui.theme.Duration
import app.rinmado.palette.ui.theme.Ease
import app.rinmado.palette.ui.theme.motionTween
import androidx.compose.foundation.background
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import app.rinmado.palette.R
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.requiredWidthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.graphicsLayer
import app.rinmado.palette.ui.theme.TypeMetric
import app.rinmado.palette.ui.theme.keyDepth
import app.rinmado.palette.ui.theme.keyReturn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import app.rinmado.palette.ui.theme.Alpha
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Timing
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AbcKey(
    state: AbcKeyState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    roomy: Boolean = false,
    feel: Int = 1,
    haptics: Boolean = true,
    onRepeat: (() -> Unit)? = null,
    clickHaptic: HapticFeedbackType = HapticFeedbackType.KeyboardTap,
    interactive: Boolean = true,
    clearKeys: Boolean = false,
    staggered: Boolean = false,
    assignmentIcon: (@Composable () -> Unit)? = null,
) {
    val wallpaperContrast = app.rinmado.palette.ui.theme.LocalWallpaperContrast.current
    val wallpaperInk = wallpaperContrast.ink
    val wallpaperEdge = wallpaperContrast.edge

    val interactions = remember { MutableInteractionSource() }
    val touched by interactions.collectIsPressedAsState()
    val feedback = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val repeatAction by rememberUpdatedState(onRepeat)
    val enabled by rememberUpdatedState(state.enabled)
    val pressFeedback by rememberUpdatedState<(()->Unit)?>(
        if (haptics && state.enabled && interactive) ({ feedback.performHapticFeedback(clickHaptic) }) else null
    )
    var activePress by remember { mutableStateOf<PressInteraction.Press?>(null) }
    var repeatJob by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(interactions) {
        interactions.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    repeatJob?.cancel()
                    activePress = interaction
                    pressFeedback?.invoke()
                }
                is PressInteraction.Release -> if (activePress == interaction.press) {
                    activePress = null
                    repeatJob?.cancel()
                }
                is PressInteraction.Cancel -> if (activePress == interaction.press) {
                    activePress = null
                    repeatJob?.cancel()
                }
                else -> Unit
            }
        }
    }
    DisposableEffect(state.enabled, onRepeat != null) {
        onDispose {
            activePress = null
            repeatJob?.cancel()
        }
    }
    val repeatLongClick: (() -> Unit)? = if (onRepeat == null) onLongClick else {
        {
            if (enabled) {
                repeatJob?.cancel()
                repeatAction?.invoke()
                // アクセシビリティの長押しは押下がないため1回だけ実行する。
                val press = activePress
                if (press != null) repeatJob = scope.launch {
                    while (enabled && activePress == press) {
                        delay(Timing.deleteRepeatMillis)
                        if (enabled && activePress == press) repeatAction?.invoke()
                    }
                }
            }
        }
    }
    val colors = MaterialTheme.colorScheme
    val down = state.enabled && (state.pressed || touched)
    val assignment = state.assignmentLabel.takeIf { state.fnVisible }
    val signal = LocalHomeStyle.current.keys == KeyStyle.Round
    val print = LocalHomeStyle.current.keys == KeyStyle.Print
    val stamped = LocalHomeStyle.current.keys == KeyStyle.Stamped
    val tactile = LocalHomeStyle.current.keys == KeyStyle.Tactile
    val decision = decisionColors()
    val darkSignal = signal && colors.surface.luminance() < 0.5f
    val signalLetter = signal && !state.functionKey && !state.fnVisible
    val round = signalLetter && LocalDensity.current.fontScale <= 1.3f
    val keyShape = if (signal && (state.enterKey || state.label == "空白" || signalLetter))
        androidx.compose.foundation.shape.CircleShape else if (stamped) androidx.compose.foundation.shape.RoundedCornerShape(Size.keyInset) else MaterialTheme.shapes.small
    val confirmed = state.enterKey && state.enterAction.confirmed
    val printing = print && confirmed
    val accent = down || state.toggled || confirmed
    val bare = clearKeys && !down && !state.toggled
    val onPhoto = bare && LocalClearWallpaper.current
    val shadow = if (onPhoto) Shadow(wallpaperEdge, blurRadius = with(LocalDensity.current) {
        Size.keyInset.toPx()
    }) else null
    val background = when {
        bare -> colors.surface.copy(alpha = 0f)
        print && state.enterKey && !accent -> colors.surfaceContainerHighest
        signal && down -> colors.onSurface
        confirmed && !down -> decision.container
        accent -> colors.primary
        assignment != null -> colors.secondaryContainer
        (stamped || tactile) && state.functionKey -> colors.surfaceContainerHigh
        stamped || tactile -> colors.surfaceContainerLowest
        signal && state.label == "Fn" -> colors.onSurface
        darkSignal && state.functionKey -> SignalDarkFunction
        darkSignal -> SignalDarkKey
        signal && state.functionKey -> colors.surfaceContainerHighest
        signal -> colors.surfaceContainerLowest
        else -> colors.surfaceContainerLow.copy(alpha = 0f)
    }
    val foreground = when {
        onPhoto -> wallpaperInk
        bare -> colors.onSurface
        signal && down -> colors.surface
        confirmed && !down -> decision.content
        accent -> colors.onPrimary
        signal && state.label == "Fn" -> colors.surface
        assignment != null -> colors.onSecondaryContainer
        else -> colors.onSurface
    }
    val depth by animateFloatAsState(
        targetValue = if (down && android.animation.ValueAnimator.areAnimatorsEnabled()) keyDepth(feel) else 1f,
        animationSpec = if (down) snap() else keyReturn(feel), label = "Key return",
    )
    val preview = down && !state.functionKey && !state.fnVisible
    val opacity by animateFloatAsState(
        targetValue = if (preview) 1f else 0f,
        animationSpec = if (preview) snap() else motionTween(Duration.short2, Ease.standard),
        label = "key preview",
    )
    // The fading layer draws on the render path; only its appearance/disappearance changes composition.
    val previewVisible by remember { derivedStateOf(structuralEqualityPolicy()) { opacity > 0f } }
    Box(
        modifier = modifier.zIndex(if (previewVisible) 1f else 0f)
            .heightIn(min = if (roomy) Size.keyRowRoomy else Size.keyRowStandard)
            .semantics {
                contentDescription = listOfNotNull(state.contentDescription, assignment).joinToString("、")
                selected = state.toggled
            }
            .combinedClickable(
                enabled = state.enabled && interactive,
                role = Role.Button,
                interactionSource = interactions,
                indication = null,
                hapticFeedbackEnabled = haptics,
                onLongClick = repeatLongClick,
                onLongClickLabel = if (state.fnVisible) "割り当てを変更" else null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
        propagateMinConstraints = true,
    ) {
        Box(
            Modifier.padding(Size.keyInset)
                .graphicsLayer { scaleX = depth; scaleY = depth }
                .then(if (round) Modifier.drawBehind { drawCircle(background) }
                    else Modifier.clip(keyShape).background(background))
                .then(if ((stamped || tactile) && !bare) Modifier.drawBehind {
                    // The bottom edge is a keycap signifier, never a new hit boundary.
                    // On press it moves inward with the existing depression animation.
                    val stroke = Size.outline.toPx()
                    val edge = if (accent) foreground else if (stamped) colors.outline else colors.outlineVariant
                    if (stamped && state.functionKey) drawRoundRect(edge,
                        topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
                        size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(Size.keyInset.toPx()),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                    val y = size.height - if (down) stroke * 3 else stroke
                    drawLine(edge, androidx.compose.ui.geometry.Offset(stroke * 2, y),
                        androidx.compose.ui.geometry.Offset(size.width - stroke * 2, y), stroke * if (down || tactile) 1 else 2)
                } else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (!bare && print && (state.label == "空白" || printing)) {
                Box(Modifier.matchParentSize().drawBehind {
                    val stroke = Size.keyInset.toPx()
                    if (printing) {
                        drawLine(colors.tertiaryContainer, androidx.compose.ui.geometry.Offset(0f, size.height),
                            androidx.compose.ui.geometry.Offset(size.width, size.height), stroke * 3)
                        drawLine(colors.tertiaryContainer, androidx.compose.ui.geometry.Offset(size.width, 0f),
                            androidx.compose.ui.geometry.Offset(size.width, size.height), stroke * 3)
                    } else if (!down) {
                        val bar = androidx.compose.ui.geometry.Size(size.width * .22f, stroke)
                        val at = androidx.compose.ui.geometry.Offset(center.x - bar.width / 2, size.height - stroke * 2)
                        drawRect(colors.tertiaryContainer, at + androidx.compose.ui.geometry.Offset(stroke * 2, stroke), bar)
                        drawRect(colors.primary, at, bar)
                    }
                })
            }
            if (!signal && state.enabled && (state.pressed || touched)) {
                Box(Modifier.matchParentSize().background(colors.onSurface.copy(alpha = Alpha.pressed)))
            }
            Column(
                Modifier.padding(vertical = Size.keyInset)
                    // Keep the outlined Enter glyph legible over arbitrary wallpaper even when idle.
                    .alpha(if ((state.enabled || state.enterKey && onPhoto) &&
                        !(state.fnVisible && state.assignmentLabel == null)) 1f else Alpha.disabled),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (assignment != null && assignmentIcon != null) {
                    Box(Modifier.size(Size.iconSmall), contentAlignment = Alignment.Center) { assignmentIcon() }
                    val large = LocalDensity.current.fontScale > 1.15f
                    if (large) {
                        // Fit the label below the icon; the full assignment remains in semantics.
                        val style = MaterialTheme.typography.labelSmall
                        BasicText(assignment, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = style.copy(color = foreground, letterSpacing = TypeMetric.noSpacing,
                                textAlign = TextAlign.Center, lineHeight = TypeMetric.keyHintLine),
                            autoSize = TextAutoSize.StepBased(
                                minFontSize = with(LocalDensity.current) { Size.compactHintMinimum.toSp() },
                                maxFontSize = style.fontSize))
                    } else Text(assignment, style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = TypeMetric.noSpacing, fontSize = if (large) MaterialTheme.typography.labelSmall.fontSize
                            else TypeMetric.keyHint), color = foreground,
                        maxLines = if (large) 3 else 1, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                } else {
                    val symbol = when (state.label) {
                        "↵" -> if (state.enterAction == EnterAction.SearchWeb || state.enterAction == EnterAction.ChooseWeb) R.drawable.search_external else R.drawable.key_enter
                        "⇧" -> R.drawable.key_shift
                        "⌫" -> R.drawable.key_delete
                        else -> null
                    }
                    if (symbol != null) Box {
                        if (onPhoto) Icon(painterResource(symbol), null,
                            Modifier.offset(y = Size.outline).size(Size.icon), tint = wallpaperEdge)
                        Icon(painterResource(symbol), null, Modifier.size(Size.icon), tint = foreground)
                    }
                    else if (state.functionKey && state.label.length == 3) {
                        val style = MaterialTheme.typography.titleMedium
                        BasicText(state.label, maxLines = 1, style = style.copy(color = foreground, shadow = shadow,
                            fontFamily = if (signal || stamped) FontFamily.Monospace else style.fontFamily),
                            autoSize = TextAutoSize.StepBased(minFontSize = TypeMetric.keyHint, maxFontSize = style.fontSize))
                    } else Text(state.label, style = when {
                        state.fnVisible -> MaterialTheme.typography.labelSmall
                        stamped && !state.functionKey -> MaterialTheme.typography.titleLarge.copy(
                            fontFamily = FontFamily.Monospace, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                            fontSize = TypeMetric.key)
                        print && !state.functionKey -> MaterialTheme.typography.titleLarge.copy(
                            fontSize = TypeMetric.key, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                        signal && state.functionKey -> MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace)
                        signal -> MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace, fontSize = TypeMetric.key)
                        state.functionKey -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleLarge.copy(fontSize = TypeMetric.key)
                    }.copy(shadow = shadow), color = foreground, textAlign = TextAlign.Center)
                }
            }
        }
        // Overlay is excluded from intrinsic measurement, hit testing and TalkBack.
        if (previewVisible) {
            // Staggered keys point between two letters. Cover both without widening the hit area.
            Box(Modifier.matchParentSize().clearAndSetSemantics {}
                .then(if (staggered) Modifier.requiredWidthIn(min = Size.keyRowRoomy) else Modifier)
                .graphicsLayer {
                    translationY = -size.height
                    alpha = opacity
                }
                .background(colors.primary, keyShape),
                contentAlignment = Alignment.Center) {
                Text(
                    state.label,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, color = colors.onPrimary,
                )
            }
        }
    }
}

@Preview(name = "Light", widthDp = 412, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Dark", widthDp = 412, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Light 2x", widthDp = 412, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Dark 2x", widthDp = 412, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun AbcKeyPreview() = CatalogPreview {
    Row(Modifier.padding(top = Size.touch)) {
        AbcKey(AbcKeyState("q"), {}, Modifier.weight(1f))
        AbcKey(AbcKeyState("n", pressed = true), {}, Modifier.weight(1f))
        AbcKey(AbcKeyState("⇧", toggled = true, functionKey = true), {}, Modifier.weight(1f))
        AbcKey(AbcKeyState("w", fnVisible = true, assignmentLabel = "Wi-Fi"), {}, Modifier.weight(1f), assignmentIcon = { CatalogIcon() })
        AbcKey(AbcKeyState("p", enabled = false), {}, Modifier.weight(1f))
    }
}
