@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.animation.ExperimentalSharedTransitionApi::class)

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

@Composable
internal fun EditHome(a: PaletteActivity, layout: LayoutOptions, preview: (LayoutOptions) -> Unit) {
    val area = windowArea()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    fun cancel() { a.overlay = null }
    fun apply() { layout.save(a); a.overlay = null }
    RinmadoBottomSheet(sheet, ::cancel, boardLeft = a.prefs.getBoolean("boardLeft", true),
        isTwoPane = area.width >= Size.wide && area.height >= Size.compactHeight && a.prefs.getBoolean("pair", true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = Space.m).verticalScroll(rememberScrollState())
            .navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ホームを編集", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = ::cancel) { Text("取消") }
                Button(onClick = ::apply) { Text("完了") }
            }
            EditGroup("時計", listOf("細字", "太字", "非表示"), listOf(0, 1, 3).indexOf(layout.face)) {
                preview(layout.copy(face = listOf(0, 1, 3)[it]))
            }
            EditGroup("位置", listOf("上", "下"), if (layout.low) 1 else 0) { preview(layout.copy(low = it == 1)) }
            EditGroup("背景", listOf("端末の壁紙", "単色"), if (layout.wall == 4) 0 else 1) {
                preview(layout.copy(wall = if (it == 0) 4 else 3))
            }
            Adjust("おすすめ件数", layout.count, 0..24) { preview(layout.copy(count = it)) }
            Adjust("おすすめ列数", layout.columns, 3..6) { preview(layout.copy(columns = it)) }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { cancel(); a.go(Page.Board) }) { Text("ウィジェットの配置") }
                TextButton(onClick = { cancel(); a.settings() }) { Text("設定") }
            }
        }
    }
}

@Composable
private fun EditGroup(title: String, values: List<String>, selected: Int, update: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.xs),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.widthIn(min = Size.touch))
        values.forEachIndexed { i, label ->
            FilterChip(i == selected, { update(i) }, label = { Text(label) })
        }
    }
}

@Composable
private fun Adjust(title: String, value: Int, range: IntRange, update: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        IconButton({ update(value - 1) }, enabled = value > range.first,
            modifier = Modifier.semantics { contentDescription = "$title を減らす" }) { Text("−") }
        Text(value.toString())
        IconButton({ update(value + 1) }, enabled = value < range.last,
            modifier = Modifier.semantics { contentDescription = "$title を増やす" }) { Text("＋") }
    }
}
