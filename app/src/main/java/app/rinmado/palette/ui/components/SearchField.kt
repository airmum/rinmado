/**
 * 判断: 選択範囲と IME の変換中範囲を失わないよう入力値を TextFieldValue で受け取る。
 * 判断: ABC 使用中は入力開始要求を転送せず、端末 IME 使用中だけ転送する。
 * 判断: 読みの照合を入力の直下に残し、フォント拡大時は帯の高さを伸ばす。
 * 判断: ツールの図形は呼び出し元のアイコンを使い、追加アイコン依存を作らない。
 */
package app.rinmado.palette.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space
import kotlinx.coroutines.awaitCancellation

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SearchField(
    state: SearchFieldState,
    onValueChange: (TextFieldValue) -> Unit,
    onBack: () -> Unit,
    onClear: () -> Unit,
    onWeb: () -> Unit,
    onLibrary: () -> Unit,
    onSubmit: () -> Unit,
    onMore: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    autofocus: Boolean = false,
    inputOnly: Boolean = false,
    webIcon: @Composable () -> Unit,
    libraryIcon: @Composable () -> Unit,
) {
    val feedback = LocalHapticFeedback.current
    val deviceIme = state.deviceIme
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(deviceIme, autofocus) {
        if (autofocus && deviceIme) {
            focus.requestFocus()
            keyboard?.show()
        }
    }
    // 入力値の更新ではセッションを再起動せず、IMEモード変更時だけinterceptorを切り替える。
    val interceptor = remember(deviceIme) {
        PlatformTextInputInterceptor { request, nextHandler ->
            if (deviceIme) nextHandler.startInputMethod(request) else awaitCancellation()
        }
    }
    // Keep the same text editor and IME connection when the first composing character arrives.
    val field = if (inputOnly) modifier.height(Size.zero).clipToBounds() else modifier
    BoxWithConstraints(field.fillMaxWidth()) {
        // Four full-width characters and the caret take priority over the duplicate library shortcut.
        val fontSize = MaterialTheme.typography.titleLarge.fontSize
        val textWidth = with(LocalDensity.current) { fontSize.toDp() } * 4
        val showLibrary = maxWidth >= Size.touch * 5 + Space.xxs * 3 + textWidth
        Row(
            Modifier.fillMaxWidth().heightIn(min = Size.searchField)
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = Space.xxs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!inputOnly) IconButton(onClick = onBack, modifier = Modifier.size(Size.touch).semantics { contentDescription = "入力をやめる" }) {
                Text("←", style = MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.weight(1f).padding(vertical = Space.xxs)) {
                InterceptPlatformTextInput(interceptor = interceptor) {
                    BasicTextField(
                        value = state.value,
                        onValueChange = onValueChange,
                        modifier = Modifier.focusRequester(focus).fillMaxWidth().heightIn(min = Size.touch)
                            .semantics { contentDescription = "そのまま入力して検索" },
                        textStyle = MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                        decorationBox = { input ->
                            Column {
                                Box(Modifier.heightIn(min = Size.touch), contentAlignment = Alignment.CenterStart) {
                                    if (!inputOnly && state.value.text.isEmpty()) {
                                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                                            val style = MaterialTheme.typography.bodyMedium
                                            val measure = rememberTextMeasurer()
                                            val hint = listOf("そのまま入力して検索", "入力して検索", "検索").firstOrNull {
                                                measure.measure(it, style, maxLines = 1).size.width <= constraints.maxWidth
                                            } ?: "検索"
                                            Text(hint, maxLines = if (LocalDensity.current.fontScale <= 1f) 1 else 2,
                                                style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    input()
                                }
                                if (state.matchedReading.isNotEmpty()) {
                                    Text("${state.matchedReading} で読みを照合", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        },
                    )
                }
            }
            if (inputOnly) return@Row
            IconButton(onClick = { feedback.performHapticFeedback(HapticFeedbackType.Confirm); onClear() }, enabled = state.value.text.isNotEmpty(), modifier = Modifier.size(Size.touch).semantics { contentDescription = "消去" }) {
                Text("×", style = MaterialTheme.typography.titleLarge)
            }
            IconButton(onClick = onWeb, modifier = Modifier.size(Size.touch).semantics { contentDescription = "Web検索先を選ぶ" }) {
                Box(Modifier.size(Size.icon), contentAlignment = Alignment.Center) { webIcon() }
            }
            if (showLibrary) IconButton(onClick = onLibrary, modifier = Modifier.size(Size.touch).semantics { contentDescription = "アプリ一覧" }) {
                Box(Modifier.size(Size.icon), contentAlignment = Alignment.Center) { libraryIcon() }
            }
            IconButton(onClick = { onMore(!showLibrary) }, modifier = Modifier.size(Size.touch).semantics {
                contentDescription = if (showLibrary) "その他" else "その他、アプリ一覧"
            }) {
                Text("⋮", style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

@Preview(name = "Light", widthDp = 412, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Dark", widthDp = 412, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Light 2x", widthDp = 412, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Dark 2x", widthDp = 412, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun SearchFieldPreview() = CatalogPreview {
    listOf(
        SearchFieldState(),
        SearchFieldState(TextFieldValue("かれn"), matchedReading = "karen"),
        SearchFieldState(TextFieldValue("かれn"), deviceIme = true, matchedReading = "karen"),
    ).forEach { state ->
        SearchField(state, {}, {}, {}, {}, {}, {}, {}, webIcon = { CatalogIcon() }, libraryIcon = { CatalogIcon() })
    }
}
