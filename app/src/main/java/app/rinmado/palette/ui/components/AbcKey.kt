/**
 * 判断: 押下の面はタッチ領域の内側だけに描き、隣のキーとのタッチ境界を共有する。
 * 判断: フォント拡大時は最小行高を超えて伸ばし、Fn の読みとアイコンを切らない。
 * 判断: Fn の割り当て名は読み上げにも含め、アイコンは呼び出し元から受け取る。
 * 判断: リピートは長押し成立後のみ開始し、Release/Cancel・無効化・離脱でキャンセルする。
 */
package app.rinmado.palette.ui.components

import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.height
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentHeight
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
    assignmentIcon: (@Composable () -> Unit)? = null,
) {
    val interactions = remember { MutableInteractionSource() }
    val touched by interactions.collectIsPressedAsState()
    val feedback = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val repeatAction by rememberUpdatedState(onRepeat)
    val enabled by rememberUpdatedState(state.enabled)
    var activePress by remember { mutableStateOf<PressInteraction.Press?>(null) }
    var repeatJob by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(interactions) {
        interactions.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    repeatJob?.cancel()
                    activePress = interaction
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
    val accent = down || state.toggled || state.enterKey
    val background = when {
        accent -> colors.primary
        assignment != null -> colors.secondaryContainer
        else -> colors.surfaceContainerLow.copy(alpha = 0f)
    }
    val foreground = when {
        accent -> colors.onPrimary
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
    Box(
        modifier = modifier.zIndex(if (opacity > 0f) 1f else 0f)
            .heightIn(min = if (roomy) Size.keyRowRoomy else Size.keyRowStandard)
            .semantics {
                contentDescription = listOfNotNull(state.contentDescription, assignment).joinToString("、")
                selected = state.toggled
            }
            .combinedClickable(
                enabled = state.enabled,
                role = Role.Button,
                interactionSource = interactions,
                indication = null,
                hapticFeedbackEnabled = haptics,
                onLongClick = repeatLongClick,
                onClick = {
                    if (haptics) feedback.performHapticFeedback(clickHaptic)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
        propagateMinConstraints = true,
    ) {
        Box(
            Modifier.padding(Size.keyInset)
                .graphicsLayer { scaleX = depth; scaleY = depth }
                .clip(MaterialTheme.shapes.small).background(background),
            contentAlignment = Alignment.Center,
        ) {
            if (state.enabled && (state.pressed || touched)) {
                Box(Modifier.matchParentSize().background(colors.onSurface.copy(alpha = Alpha.pressed)))
            }
            Column(
                Modifier.padding(vertical = Size.keyInset)
                    .alpha(if (state.enabled && !(state.fnVisible && state.assignmentLabel == null)) 1f else Alpha.disabled),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (assignment != null && assignmentIcon != null) {
                    Box(Modifier.size(Size.iconSmall), contentAlignment = Alignment.Center) { assignmentIcon() }
                    val large = LocalDensity.current.fontScale > 1.15f
                    Text(assignment, style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = TypeMetric.noSpacing, fontSize = if (large) MaterialTheme.typography.labelSmall.fontSize
                            else TypeMetric.keyHint), color = foreground,
                        maxLines = if (large) 3 else 1, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                } else {
                    val symbol = when (state.label) {
                        "↵" -> R.drawable.key_enter
                        "⇧" -> R.drawable.key_shift
                        "⌫" -> R.drawable.key_delete
                        else -> null
                    }
                    if (symbol != null) Icon(painterResource(symbol), null, Modifier.size(Size.icon), tint = foreground)
                    else Text(state.label, style = when {
                        state.fnVisible -> MaterialTheme.typography.labelSmall
                        state.functionKey -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleLarge.copy(fontSize = TypeMetric.key)
                    }, color = foreground, textAlign = TextAlign.Center)
                }
            }
        }
        // Overlay is excluded from intrinsic measurement, hit testing and TalkBack.
        if (opacity > 0f) {
            Box(Modifier.matchParentSize().clearAndSetSemantics {}
                .wrapContentHeight(Alignment.Top, unbounded = true).offset(y = -Size.touch)
                .height(Size.touch).alpha(opacity)
                .background(colors.primary, MaterialTheme.shapes.small),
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
