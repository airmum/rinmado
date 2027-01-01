package app.rinmado.palette

import android.app.WallpaperManager
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import app.rinmado.palette.ui.components.*
import app.rinmado.palette.ui.theme.*

@Composable
internal fun SettingsState.AppearanceSettings() {
    Preview(setOf("theme", "palette"), "明暗 配色 画面全体の明るさ キーやボタンの色", {
        RinmadoTheme(Appearance.from(int("theme", 1)), Palette.from(int("palette", 2))) {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                .clearAndSetSemantics { contentDescription = "配色とキーの見本" }
                .padding(Space.s), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("テーマの見本", style = MaterialTheme.typography.labelMedium)
                Surface(shape = MaterialTheme.shapes.medium) {
                    if (LocalHomeStyle.current.clock != ClockFace.Type)
                        // The actual clock-size preview lives immediately below the appearance choices.
                        ClockDisplay(ClockDisplayState(), Modifier.padding(Space.xs).layout { measurable, constraints ->
                            val child = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                            layout(child.width / 2, child.height / 2) {
                                child.placeWithLayer(0, 0) {
                                    scaleX = .5f
                                    scaleY = .5f
                                    transformOrigin = TransformOrigin(0f, 0f)
                                }
                            }
                        })
                    else Text("7:42", Modifier.padding(Space.xs), style = MaterialTheme.typography.headlineMedium)
                }
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
                    Text("アプリを検索", Modifier.fillMaxWidth().padding(Space.s))
                }
                Row(Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)) {
                    "ABCDE".forEach { AbcKey(AbcKeyState(it.toString()), {}, Modifier.weight(1f), interactive = false) }
                    AbcKey(AbcKeyState("↵", functionKey = true, enterKey = true), {}, Modifier.weight(1f), interactive = false)
                }
            }
        }
    }) {
        Choice("theme", "明暗", "画面全体の明るさを選びます", 1, listOf("端末に合わせる", "ライト", "ダーク"))
        val palettes = Palette.entries
        val labels = palettes.map { it.label }
        val detail = "時計とキーボードのデザインを選びます"
        if (matches("palette", "テーマと配色", detail, *labels.toTypedArray())) {
            val current = Palette.from(int("palette", Palette.Paper.pref))
            SettingsChoice("テーマと配色", detail, labels, palettes.indexOf(current), swatch = { index ->
                val edge = MaterialTheme.colorScheme.outlineVariant
                RinmadoTheme(Appearance.from(int("theme", 1)), palettes[index]) {
                    val colors = MaterialTheme.colorScheme
                    Row(Modifier.size(Size.touch, Size.iconSmall).clip(CircleShape)
                        .border(Size.outline, edge, CircleShape)) {
                        for (color in colors.swatch(LocalHomeStyle.current)) {
                            Spacer(Modifier.weight(1f).fillMaxHeight().background(color))
                        }
                    }
                }
            }) { index -> update { putInt("palette", palettes[index].pref) } }
        }
    }
    AppIconSettings()
    Preview(setOf("face", "one.clockLow", HOME_CALENDAR), "時計 カレンダー 時計を下に置く 位置", {
        Box(Modifier.fillMaxWidth().heightIn(min = Size.clockDial).padding(Space.s),
            contentAlignment = if (flag("one.clockLow", false)) Alignment.BottomCenter else Alignment.TopCenter) {
            val face = int("face", 0)
            val calendar = flag(HOME_CALENDAR, false)
            if (face == ANALOG_HOME_FACE || calendar) HomeInstruments(
                java.time.ZonedDateTime.parse("2026-12-22T07:42:00+09:00"), face, calendar,
                Modifier.height(Size.widgetPreviewTall).clearAndSetSemantics { contentDescription = "時計とカレンダーの見本" })
            else if (face == 3) Text("時計は非表示です")
            else ClockDisplay(ClockDisplayState(style = if (face == 1) ClockStyle.Bold else ClockStyle.Light))
        }
    }) {
        Choice("face", "ホームの時計", "時計の種類を選びます", 0,
            listOf("デジタル（細字）", "デジタル（太字）", "アナログ", "非表示"), listOf(0, 1, ANALOG_HOME_FACE, 3))
        Toggle(HOME_CALENDAR, "ホームのカレンダー", "画面の空きに合わせて月・週・日付を表示します", false)
        Toggle("one.clockLow", "時計を下に置く", "時計の位置が入力帯に近づきます", false)
    }

    var pickClock by remember { mutableStateOf(false) }
    val clock = saved["clockApp"]
    Action("clockApp", "時計の起動先", "時計を押すと選んだアプリを開きます",
        apps.find { it.id() == clock }?.title() ?: "未設定") { pickClock = true }
    if (pickClock) SettingsAppPicker(apps, { pickClock = false }) { update { putString("clockApp", it) } }

    Preview(setOf("wall", "home.clearKeys"), "壁紙 ホームの背景 キーボード 透過", {
        val wallpaper = int("wall", 3) == 4
        val color = remember(wallpaper, a.revision) {
            if (wallpaper) runCatching {
                WallpaperManager.getInstance(a).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                    ?.primaryColor?.toArgb()?.let { Color(it) }
            }.getOrNull() else null
        }
        Column(Modifier.fillMaxWidth().padding(Space.xs), horizontalAlignment = Alignment.CenterHorizontally) {
            // The system exposes representative colors without giving the launcher access to private photos.
            Text(when {
                !wallpaper -> "単色"
                color == null -> "壁紙の色を取得できません"
                else -> "端末の壁紙の代表色"
            }, style = MaterialTheme.typography.labelMedium)
            Column(Modifier.layout { measurable, constraints ->
                val child = measurable.measure(constraints.copy(minWidth = 0))
                layout(child.width / 3, child.height / 3) {
                    child.placeWithLayer(0, 0) {
                        scaleX = 1f / 3
                        scaleY = 1f / 3
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                }
            }.fillMaxWidth().background(color ?: MaterialTheme.colorScheme.surface)
                .clearAndSetSemantics { contentDescription = "ホームの縮小見本" },
                horizontalAlignment = Alignment.CenterHorizontally) {
                val clear = flag("home.clearKeys", false)
                val previewBackground = color ?: MaterialTheme.colorScheme.surface
                CompositionLocalProvider(LocalClearWallpaper provides (wallpaper && clear),
                    LocalWallpaperContrast provides wallpaperContrast(previewBackground.luminance() > .5f)) {
                    Spacer(Modifier.height(Space.l))
                    if (int("face", 0) == ANALOG_HOME_FACE || flag(HOME_CALENDAR, false))
                        HomeInstruments(java.time.ZonedDateTime.parse("2026-12-22T07:42:00+09:00"),
                            int("face", 0), flag(HOME_CALENDAR, false), Modifier.height(Size.widgetPreviewTall))
                    else if (int("face", 0) != 3) Surface(shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = if (wallpaper && clear) 0f else 1f)) {
                        ClockDisplay(ClockDisplayState(style = if (int("face", 0) == 1) ClockStyle.Bold else ClockStyle.Light))
                    }
                    Spacer(Modifier.height(Size.clockDial))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        repeat(int("suggestionCount", 4).coerceIn(0, 4)) {
                            Surface(Modifier.size(Size.appIcon), shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.primaryContainer) {}
                        }
                    }
                    Spacer(Modifier.height(Space.l))
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = if (clear) 0f else 1f)) {
                        Text("アプリを検索", Modifier.fillMaxWidth().padding(Space.m),
                            style = LocalTextStyle.current.overWallpaper())
                    }
                    AbcKeyboard(AbcKeyboardState(enabled = false, roomy = int("home.abcSize.v2", 48) == 56,
                        clearKeys = clear),
                        {}, {}, {}, {}, {}, {}, {}, {}, assignmentIcon = {})
                }
            }
        }
    }) {
        Choice("wall", "壁紙", "ホームの背景を選びます", 3, listOf("端末の壁紙", "単色"), listOf(4, 3))
        Toggle("home.clearKeys", "待機中のキーボードを透過", "入力前はキーと検索・通知欄の背景を消します。壁紙では時計とアプリ名も透過します", false)
        Action("wall wallpaper 壁紙", "端末の壁紙を変更", "Androidの壁紙選択画面を開きます") {
            a.launch(Intent(Intent.ACTION_SET_WALLPAPER))
        }
    }

    Action("home", "ホームアプリ", "Androidの既定のホームを選びます") {
        a.launch(android.content.Intent(android.provider.Settings.ACTION_HOME_SETTINGS))
    }
    Toggle("statusBarVisible", "ステータスバーを表示", "画面上端に電池残量などが出ます", true)
    Toggle("pair", "内画面を左右に分ける", "時計や予定と入力欄を並べます", true)
    Toggle("boardLeft", "情報を左に置く", "時計やウィジェットが左側に移ります", true)
    listOf("outer" to "外画面", "inner" to "内画面").forEach { (k, name) ->
        Choice(k + "Library", name + "のアプリ一覧", "一覧の表示方法を選びます", 0, listOf("自動", "グリッド", "リスト"))
        Choice(k + "Columns", name + "の列数", "幅に応じて列数を調整します", 0,
            listOf("自動") + (2..10).map { "$it 列" }, listOf(0) + (2..10))
        Choice(k + "Density", name + "の密度", "一覧に並ぶアプリの間隔を変えます", 1,
            listOf("ゆったり", "標準", "詰める"))
    }
}

@Composable
internal fun SettingsState.TilePreview() {
    val count = int("suggestionCount", 4).coerceIn(0, 24)
    val columns = int("suggestionColumns", 4).coerceIn(3, 6)
    val labels = listOf("時計", "写真", "天気", "電卓", "メモ", "地図")
    Column(Modifier.clearAndSetSemantics { contentDescription = "おすすめの見本、${count}件" }) {
        Text("おすすめの見本", Modifier.padding(Space.s), style = MaterialTheme.typography.labelMedium)
        if (count == 0) Text("おすすめは非表示です", Modifier.padding(Space.m))
        (0 until count).chunked(columns).forEach { chunk ->
            Row {
                chunk.forEach { i ->
                    val name = labels[i % labels.size]
                    val badge = if (i == 0 && flag("suggestionBadges", true)) 3 else 0
                    AppTile(AppTileState(name, badge), {}, Modifier.weight(1f),
                        showName = flag("suggestionNames", true), interactive = false) {
                        Surface(Modifier.size(Size.appIcon), shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.secondaryContainer) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(name.take(1), maxLines = 1, overflow = TextOverflow.Clip)
                            }
                        }
                    }
                }
                if (chunk.size < columns) Spacer(Modifier.weight((columns - chunk.size).toFloat()))
            }
        }
    }
}
