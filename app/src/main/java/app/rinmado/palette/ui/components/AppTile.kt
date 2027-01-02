/**
 * 判断: アイコンの端末側 adaptive mask を保つため、この部品ではクリップしない。
 * 判断: ラベルは 2 行分を常に確保し、押下の面だけをタイルの角丸に合わせる。
 * 判断: バッジは非正数なら隠し、正数は省略せず error の面に表示する。
 */
package app.rinmado.palette.ui.components

import app.rinmado.palette.ui.theme.LocalClearWallpaper
import app.rinmado.palette.ui.theme.overWallpaper
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.rinmado.palette.ui.theme.Alpha
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space

@Composable
fun AppTile(
    state: AppTileState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    wallpaper: Boolean = false,
    showName: Boolean = true,
    interactive: Boolean = true,
    icon: @Composable () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val touched by interactions.collectIsPressedAsState()
    Box(
        modifier.widthIn(min = Size.touch).heightIn(min = Size.touch)
            .semantics(mergeDescendants = true) { if (!showName) contentDescription = state.label }
            .combinedClickable(enabled = interactive, interactionSource = interactions, indication = null, role = Role.Button,
                onLongClick = onLongClick, onLongClickLabel = "選択", hapticFeedbackEnabled = true, onClick = onClick),
        contentAlignment = Alignment.TopCenter,
    ) {
        if (touched || state.pressed) {
            Box(Modifier.matchParentSize().clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = Alpha.pressed)))
        }
        Column(Modifier.padding(horizontal = Space.xxs, vertical = Space.xs), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(Size.appIcon)) {
                Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) { icon() }
                if (state.badgeCount > 0) {
                    AppBadge(state.badgeCount, Modifier.align(Alignment.TopEnd))
                }
            }
            if (showName) Text(
                state.label,
                modifier = Modifier.padding(top = Space.xxs).then(if (wallpaper)
                    Modifier.background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (LocalClearWallpaper.current) 0f else Alpha.wallpaperPill),
                        MaterialTheme.shapes.extraLarge).padding(horizontal = Space.xxs)
                    else Modifier),
                style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurface).overWallpaper(),
                textAlign = TextAlign.Center,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The same count and accessible label in both icon grids and full-width rows. */
@Composable
internal fun AppBadge(count: Int, modifier: Modifier = Modifier) {
    if (count <= 0) return
    Box(modifier.widthIn(min = Size.badge).heightIn(min = Size.badge)
        .background(MaterialTheme.colorScheme.error, MaterialTheme.shapes.extraLarge)
        .padding(horizontal = Space.xxs)
        .clearAndSetSemantics { contentDescription = "通知${count}件" }, contentAlignment = Alignment.Center) {
        Text(count.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onError, maxLines = 1)
    }
}

@Preview(name = "Light", widthDp = 412, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Dark", widthDp = 412, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Light 2x", widthDp = 412, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Dark 2x", widthDp = 412, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun AppTilePreview() = CatalogPreview {
    Row {
        listOf(AppTileState("カレンダー"), AppTileState("地図", pressed = true), AppTileState("メッセージ", badgeCount = 1)).forEach { state ->
            AppTile(state, {}, Modifier.weight(1f), icon = { CatalogIcon(Modifier.size(Size.appIcon)) })
        }
    }
}
