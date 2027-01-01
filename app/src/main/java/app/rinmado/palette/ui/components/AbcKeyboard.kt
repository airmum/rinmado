/**
 * 判断: 4 行目と記号・長押し数字は既存 KeyInput の順を写し、Java への依存を持たない。
 * 判断: 文字キーは等幅、機能キーと空白は既存の比率を保ち、行内にタッチの隙間を作らない。
 * 判断: Fn 中の未割り当てキーは通常入力を無効にし、長押しの割り当て操作を残す。
 * 判断: Fn ヒントは Fn 表示中だけ描く。
 */
package app.rinmado.palette.ui.components

import android.content.res.Configuration
import app.rinmado.palette.ui.theme.LocalHomeStyle
import app.rinmado.palette.ui.theme.KeyStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import app.rinmado.palette.ui.theme.Size
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import app.rinmado.palette.ui.theme.LayoutRatio
import app.rinmado.palette.ui.theme.Space

@Composable
fun AbcKeyboard(
    state: AbcKeyboardState,
    onInput: (String) -> Unit,
    onModeChange: (AbcKeyboardMode) -> Unit,
    onShiftChange: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onEnter: () -> Unit,
    onDeviceIme: () -> Unit,
    onFnAction: (String) -> Unit,
    onFnAssignment: (String) -> Unit,
    modifier: Modifier = Modifier,
    assignmentIcon: @Composable (FnAssignment) -> Unit,
) {
    // Swap in place. Keeping an outgoing Fn composition alive exposes stale shortcuts.
    val mode = state.mode
    val short = windowArea().height < Size.compactHeight
    val rim = MaterialTheme.colorScheme.outlineVariant
    val keysStyle = LocalHomeStyle.current.keys
    val ruled = !state.clearKeys && (keysStyle == KeyStyle.Ruled || keysStyle == KeyStyle.Print)
    Column(modifier.fillMaxWidth().then(if (state.clearKeys) Modifier else Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow))
        .semantics { isTraversalGroup = true }) {
        val letters = listOf("QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM")
        val symbols = listOf("1234567890", "-/:()@#?!", ".,+*=_%")
        val rows = (if (mode == AbcKeyboardMode.Symbols) symbols else letters)
            .map { it.map(Char::toString) }.toMutableList()
        rows[2] = listOf("⇧") + rows[2] + "⌫"
        rows += listOf("Fn", if (mode == AbcKeyboardMode.Symbols) "ABC" else "123", "空白", "あ", "↵")
        rows.forEachIndexed { rowIndex, keys ->
            Row(
                // On low screens each row gets a fair share before enlarged Fn labels
                // can consume the space reserved for the last row (including Enter).
                Modifier.fillMaxWidth().then(if (short) Modifier.weight(1f, fill = false) else Modifier)
                    .height(IntrinsicSize.Min)
                    // Later rows draw last so their upward previews cover the row above.
                    .drawBehind {
                        if (ruled && rowIndex > 0) {
                            val pad = Space.xs.toPx()
                            drawLine(rim, Offset(pad, 0f), Offset(size.width - pad, 0f), Size.outline.toPx())
                        }
                    }.semantics { isTraversalGroup = true }
                    .padding(horizontal = if (rowIndex == 1) Space.m else app.rinmado.palette.ui.theme.Size.zero),
            ) {
                keys.forEach { key ->
                    val letter = key.length == 1 && key[0] in 'A'..'Z'
                    val assignment = if (letter && mode == AbcKeyboardMode.Fn) state.assignments.firstOrNull { it.key == key } else null
                    val shiftKey = key == "⇧"
                    val functionKey = rowIndex == 3 || shiftKey || key == "⌫"
                    val keyLabel = if (letter && !state.shift) key.lowercase() else key
                    val showAssignment = assignment != null && mode == AbcKeyboardMode.Fn
                    val toggled = (shiftKey && state.shift && mode == AbcKeyboardMode.Letters) ||
                        (key == "Fn" && mode == AbcKeyboardMode.Fn) ||
                        (key == "ABC" && mode == AbcKeyboardMode.Symbols)
                    val click: () -> Unit = {
                        when (key) {
                            "Fn" -> onModeChange(if (mode == AbcKeyboardMode.Fn) AbcKeyboardMode.Letters else AbcKeyboardMode.Fn)
                            "123", "ABC" -> onModeChange(if (mode == AbcKeyboardMode.Symbols) AbcKeyboardMode.Letters else AbcKeyboardMode.Symbols)
                            "⇧" -> onShiftChange(!state.shift)
                            "⌫" -> onDelete()
                            "空白" -> onInput(" ")
                            "あ" -> onDeviceIme()
                            "↵" -> onEnter()
                            else -> if (mode == AbcKeyboardMode.Fn) {
                                if (assignment != null) onFnAction(key)
                            } else onInput(keyLabel)
                        }
                    }
                    val longClick: (() -> Unit)? = if (letter) {
                        {
                            if (mode == AbcKeyboardMode.Fn) onFnAssignment(key)
                            else {
                                val digitIndex = letters.first().indexOf(key)
                                onInput(if (digitIndex >= 0) symbols.first()[digitIndex].toString() else keyLabel)
                            }
                        }
                    } else null
                    AbcKey(
                        state = AbcKeyState(
                            label = keyLabel,
                            contentDescription = when (key) {
                                "⇧" -> "シフト"
                                "⌫" -> "削除"
                                "あ" -> "端末キーボード"
                                "↵" -> when (state.enterAction) {
                                    EnterAction.Idle -> "決定"
                                    EnterAction.Pending -> "決定、検索中"
                                    EnterAction.Unavailable -> "決定、候補を確認できません"
                                    EnterAction.Open -> "決定、選択した候補を開く"
                                    EnterAction.AppInfo -> "決定、アプリ情報を開く"
                                    EnterAction.SearchWeb -> "決定、${state.webProvider ?: "先頭のWeb検索先"}で検索"
                                    EnterAction.ChooseWeb -> "Web検索先を選ぶ"
                                }
                                else -> keyLabel
                            },
                            enabled = state.enabled && (!shiftKey || mode == AbcKeyboardMode.Letters) &&
                                (key != "↵" || state.enterAction.acceptsPress),
                            toggled = toggled,
                            functionKey = functionKey,
                            enterKey = key == "↵",
                            enterAction = if (key == "↵") state.enterAction else EnterAction.Idle,
                            fnVisible = mode == AbcKeyboardMode.Fn && letter,
                            assignmentLabel = if (showAssignment) assignment?.label else null,
                        ),
                        onClick = click,
                        modifier = Modifier.weight(when {
                            key == "空白" -> LayoutRatio.spaceKey
                            functionKey -> LayoutRatio.functionKey
                            else -> LayoutRatio.letterKey
                        }).fillMaxHeight().drawBehind {
                            if (ruled && rowIndex == 3 && key != "Fn") {
                                val dy = Space.s.toPx()
                                drawLine(rim, Offset(0f, center.y - dy), Offset(0f, center.y + dy), Size.outline.toPx())
                            }
                        },
                        onLongClick = longClick,
                        onRepeat = if (key == "⌫") onDelete else null,
                        clickHaptic = if (shiftKey || key == "Fn" || key == "123" || key == "ABC") {
                            if (toggled) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn
                        } else HapticFeedbackType.KeyboardTap,
                        roomy = state.roomy,
                        clearKeys = state.clearKeys,
                        staggered = rowIndex > 0,
                        haptics = state.haptics,
                        feel = state.feel,
                        assignmentIcon = if (showAssignment) {
                            { assignmentIcon(assignment) }
                        } else null,
                    )
                }
            }
        }
    }
}

class AbcKeyboardPreviewModes : PreviewParameterProvider<AbcKeyboardMode> {
    override val values = AbcKeyboardMode.entries.asSequence()
}

@Preview(name = "Light", widthDp = 412, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Dark", widthDp = 412, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Light 2x", widthDp = 412, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Dark 2x", widthDp = 412, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun AbcKeyboardPreview(@PreviewParameter(AbcKeyboardPreviewModes::class) mode: AbcKeyboardMode) = CatalogPreview {
    AbcKeyboard(
        state = AbcKeyboardState(mode = mode, assignments = listOf(FnAssignment("W", "Wi-Fi"), FnAssignment("C", "カメラ"))),
        onInput = {}, onModeChange = {}, onShiftChange = {}, onDelete = {}, onEnter = {},
        onDeviceIme = {}, onFnAction = {}, onFnAssignment = {}, assignmentIcon = { CatalogIcon() },
    )
}
