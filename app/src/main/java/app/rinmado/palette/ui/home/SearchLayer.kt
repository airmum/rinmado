@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package app.rinmado.palette

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.*
import app.rinmado.palette.DeviceIndex.Entry
import app.rinmado.palette.ui.components.*
import app.rinmado.palette.ui.theme.*
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun SearchLayer(a: PaletteActivity, home: HomeState, apps: List<Entry>, version: Int, preview: Boolean = false) {
    val progress = remember { Animatable(if (preview) 1f else 0f) }
    val scope = rememberCoroutineScope()
    val motion = rememberMotionScale()
    val blur = with(LocalDensity.current) { Size.layerBlur.roundToPx() }
    val keyboardOnly = home.value.text.isEmpty() && a.prefs.getBoolean("shortcut.clear", true)
    if (!preview && !keyboardOnly) DisposableEffect(a, blur) {
        val enabled = a.windowManager.isCrossWindowBlurEnabled
        if (enabled) a.window.setBackgroundBlurRadius(blur)
        onDispose { if (enabled) a.window.setBackgroundBlurRadius(0) }
    }
    if (!preview) LaunchedEffect(Unit) {
        progress.animateTo(1f, motionTween(Duration.medium2, Ease.emphasizedDecelerate, motion))
    }
    fun close() {
        scope.launch {
            progress.animateTo(0f, motionTween(Duration.short4, Ease.emphasizedAccelerate, motion))
            a.finish()
        }
    }
    PredictiveBackHandler(enabled = !preview && a.page == Page.Home && a.overlay == null) { events ->
        try {
            events.collect { if (motion > 0f) progress.snapTo(1f - it.progress) }
            close()
        } catch (_: CancellationException) {
            scope.launch { progress.animateTo(1f, motionTween(Duration.short4, Ease.standard, motion)) }
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        val dim = if (keyboardOnly) 0f else Alpha.scrim * progress.value
        Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = dim))
            .clickable(interactionSource = null, indication = null, onClickLabel = "検索を閉じる") { close() })
        Surface(Modifier.safeDrawingPadding().padding(Space.xs).widthIn(max = Size.sheetWidth).fillMaxWidth()
            .graphicsLayer { translationY = size.height * (1f - progress.value) },
            shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh
                .copy(alpha = if (keyboardOnly) 0f else 1f)) {
            Column {
                if (!keyboardOnly || home.ime) Field(a, home, inputOnly = keyboardOnly)
                if (!keyboardOnly) Box(Modifier.weight(1f, fill = false).heightIn(max = Size.resultRow * 5)) {
                    Results(a, home, true)
                }
                Keys(a, home, apps, version)
            }
        }
    }
}
