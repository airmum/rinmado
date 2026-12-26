package app.rinmado.palette.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import app.rinmado.palette.ui.components.*
import app.rinmado.palette.ui.theme.Palette
import app.rinmado.palette.ui.theme.RinmadoTheme
import app.rinmado.palette.ui.theme.Space

/** A trial-only interaction fixture. No app data, notification service or saved state. */
class ComponentCheckActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setRecentsScreenshotEnabled(false)
        setContent { RinmadoTheme(palette = Palette.Brand) { Checks() } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Checks() {
    var field by remember { mutableStateOf(TextFieldValue()) }
    var keyboard by remember { mutableStateOf(AbcKeyboardState()) }
    var ime by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf(false) }
    fun replace(text: String, delete: Boolean = false) {
        val end = field.selection.max
        val start = if (delete && field.selection.collapsed && end > 0)
            field.text.offsetByCodePoints(end, -1) else field.selection.min
        field = TextFieldValue(field.text.replaceRange(start, end, text), TextRange(start + text.length))
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState())
            .padding(vertical = Space.m), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            Text("Rinmado 部品検証", Modifier.padding(horizontal = Space.m), style = MaterialTheme.typography.headlineSmall)
            Text("テスト用の文字だけを入力してください。保存や検索は行いません。",
                Modifier.padding(horizontal = Space.m), style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.padding(horizontal = Space.m), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                FilledTonalButton(onClick = { sheet = true }) { Text("シート") }
                FilledTonalButton(onClick = { dialog = true }) { Text("ダイアログ") }
            }
            TextButton(onClick = { ime = !ime }) { Text(if (ime) "ABCに戻す" else "端末IMEに切替") }
            Text("文字数 ${field.text.codePointCount(0, field.text.length)}", Modifier.padding(horizontal = Space.m))
            SearchField(SearchFieldState(field, ime), { field = it }, { ime = false },
                { field = TextFieldValue() }, { sheet = true }, { dialog = true }, { ime = false },
                { sheet = true }, webIcon = { Text("▤") }, libraryIcon = { Text("▦") })
            if (!ime) AbcKeyboard(
                keyboard, { replace(it) }, { keyboard = keyboard.copy(mode = it) },
                { keyboard = keyboard.copy(shift = it) }, { replace("", delete = true) },
                { sheet = true }, { ime = true }, {}, {}, assignmentIcon = { CatalogIcon() },
            )
        }
        if (sheet) RinmadoBottomSheet(rememberModalBottomSheetState(), { sheet = false }) {
            Text("保護されたテスト用シート", Modifier.padding(Space.l))
            TextButton(onClick = { sheet = false }) { Text("閉じる") }
        }
        if (dialog) ChoiceDialog("保護された選択画面", listOf(ChoiceOption("sample", "確認用")),
            setOf("sample"), ChoiceMode.Single, {}, { dialog = false }, { dialog = false })
    }
}
