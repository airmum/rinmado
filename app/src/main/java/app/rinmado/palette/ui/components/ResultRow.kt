/**
 * 判断: 読み・一致範囲は検索側から受け取り、この部品で検索やローマ字変換を行わない。
 * 判断: 起動失敗は行内の error 色の文で示し、再度押す操作を残す。
 * 判断: 名前 2 行と読みを守るため、フォント拡大時は規定行高を最小値として伸ばす。
 * 判断: 選択位置の移動補間はリスト側が担当し、この部品は受け取った選択位置に描く。
 */
package app.rinmado.palette.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import app.rinmado.palette.ui.theme.LocalHomeStyle
import app.rinmado.palette.ui.theme.SelectionStyle
import app.rinmado.palette.ui.theme.SignalRed
import app.rinmado.palette.ui.theme.SignalOnRed
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import app.rinmado.palette.ui.theme.Size
import app.rinmado.palette.ui.theme.Space

@Composable
fun ResultRow(
    state: ResultRowState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val signal = LocalHomeStyle.current.selection == SelectionStyle.Pill
    val foreground = if (state.selected) colors.onSecondaryContainer else colors.onSurface
    Row(
        modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = Size.resultRow)
            .then(if (signal) Modifier.padding(horizontal = Space.xs, vertical = Space.xxs)
                .clip(androidx.compose.foundation.shape.CircleShape) else Modifier)
            .background(if (state.selected) colors.secondaryContainer else colors.surface)
            .semantics(mergeDescendants = true) { selected = state.selected }
            .clickable(enabled = state.enabled, role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!signal) Box(Modifier.width(Size.indicator).fillMaxHeight().background(if (state.selected) colors.primary else colors.surface))
        Box(Modifier.padding(start = Space.s, end = Space.m).size(Size.cardIcon), contentAlignment = Alignment.Center) { icon() }
        Column(Modifier.weight(1f).padding(vertical = Space.xs)) {
            Text(state.label, style = MaterialTheme.typography.titleMedium, color = foreground, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (state.detail.isNotBlank()) Text(state.detail, style = MaterialTheme.typography.labelMedium,
                color = if (state.selected) foreground else colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (state.reading.isNotEmpty()) {
                val reading = buildAnnotatedString {
                    append(state.alias?.let { "別名 $it · " } ?: "読み ")
                    val prefixLength = length
                    append(state.reading)
                    val start = state.matchStart.coerceIn(0, state.reading.length)
                    val end = state.matchEnd.coerceIn(start, state.reading.length)
                    if (start < end) addStyle(SpanStyle(color = if (state.selected) colors.onSecondaryContainer else colors.primary, textDecoration = TextDecoration.Underline), prefixLength + start, prefixLength + end)
                }
                Text(reading, style = MaterialTheme.typography.labelSmall, color = if (state.selected) foreground else colors.onSurfaceVariant)
            }
            state.failureMessage?.let { message ->
                Text(message, color = colors.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
        if (state.selected) {
            val action = Modifier.padding(horizontal = Space.xs)
                .background(if (signal) SignalRed else colors.primary,
                    if (signal) androidx.compose.foundation.shape.CircleShape else MaterialTheme.shapes.small)
                .padding(horizontal = Space.xs, vertical = Space.xxs)
            val ink = if (signal) SignalOnRed else colors.onPrimary
            Row(action, verticalAlignment = Alignment.CenterVertically) {
                Text(if (state.retry) "再決定" else state.actionLabel, maxLines = 1, color = ink,
                    style = MaterialTheme.typography.labelLarge)
                androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(app.rinmado.palette.R.drawable.key_enter),
                    null, Modifier.padding(start = Space.xxs).size(Size.iconSmall), tint = ink)
            }
        } else {
            Box(Modifier.width(Space.m))
        }
    }
}

@Preview(name = "Light", widthDp = 412, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Dark", widthDp = 412, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Light 2x", widthDp = 412, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Dark 2x", widthDp = 412, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun ResultRowPreview() = CatalogPreview {
    listOf(
        ResultRowState("予定表", reading = "karendaa", matchEnd = 5, alias = "かれんだー"),
        ResultRowState("カレンダー", selected = true, reading = "karendaa", matchEnd = 5),
        ResultRowState("カレンダー", failureMessage = "起動失敗"),
    ).forEach { state -> ResultRow(state, {}, icon = { CatalogIcon(Modifier.size(Size.appIcon)) }) }
}
