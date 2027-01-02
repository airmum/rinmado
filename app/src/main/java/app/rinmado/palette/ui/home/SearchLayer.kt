package app.rinmado.palette

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import app.rinmado.palette.DeviceIndex.Entry
import app.rinmado.palette.ui.components.*
import app.rinmado.palette.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun SearchLayer(a: PaletteActivity, home: HomeState, apps: List<Entry>, version: Int, preview: Boolean = false) {
    val progress = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val motion = rememberMotionScale()
    val keyboardOnly = home.value.text.isEmpty() && a.prefs.getBoolean("shortcut.clear", true)
    val area = windowArea()
    val paired = pairedHome(area, a.prefs.getBoolean("pair", true))
    val left = a.prefs.getBoolean("boardLeft", true)
    val insets = dockInsets()

    var closing by remember { mutableStateOf(false) }
    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            progress.animateTo(0f, motionTween(Duration.short4, Ease.emphasizedAccelerate, motion))
            a.finish()
        }
    }
    PredictiveBackHandler(enabled = !preview && !closing && a.page == Page.Home && a.overlay == null &&
        home.mode != AbcKeyboardMode.Fn) { events ->
        try {
            events.collect { if (motion > 0f) progress.snapTo(1f - it.progress) }
            close()
        } catch (_: CancellationException) {
            if (!closing) scope.launch {
                if (!closing) progress.animateTo(1f, motionTween(Duration.short4, Ease.standard, motion))
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        // A tap on the exposed app dismisses search. Never cover it with a scrim or blur.
        Box(Modifier.matchParentSize().clickable(interactionSource = null, indication = null,
            onClickLabel = "検索を閉じる") { close() })
        BoxWithConstraints(Modifier.fillMaxSize()
            .windowInsetsPadding(insets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .graphicsLayer { alpha = progress.value }) {
            val besideKeys = resultsBesideKeys(area, maxWidth, home.ime)
            val split = paired || besideKeys
            val companionWidth = companionPaneWidth(maxWidth)
            val resultPanel: @Composable (Modifier) -> Unit = { modifier ->
                if (!keyboardOnly && home.value.text.isNotEmpty()) {
                    ComponentPanel(modifier.fillMaxWidth(), SurfaceRole.Floating) {
                        Results(a, home, true)
                    }
                }
            }
            val companion: @Composable () -> Unit = {
                // The counterpart of Home's information pane remains clear. In short
                // landscape, results occupy it so the dock can stay at the same anchor.
                Column(Modifier.width(companionWidth).fillMaxHeight()
                    .windowInsetsPadding(insets.only(WindowInsetsSides.Bottom)),
                    verticalArrangement = Arrangement.Bottom) {
                    if (besideKeys) resultPanel(Modifier.heightIn(max = Size.resultRow * 5))
                }
            }
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.Bottom) {
                if (split && left) companion()
                Column(Modifier.weight(1f).fillMaxHeight().semantics { isTraversalGroup = true },
                    verticalArrangement = Arrangement.Bottom) {
                    if (!besideKeys) resultPanel(Modifier.weight(1f, fill = false).heightIn(max = Size.resultRow * 5))
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = androidx.compose.ui.graphics.RectangleShape) {
                        Column(Modifier.windowInsetsPadding(insets.only(WindowInsetsSides.Bottom))) {
                            if (!keyboardOnly || home.ime) CommandBand(clear = false) {
                                Field(a, home, inputOnly = keyboardOnly)
                            }
                            Keys(a, home, apps, version)
                        }
                    }
                }
                if (split && !left) companion()
            }
        }
    }
}
