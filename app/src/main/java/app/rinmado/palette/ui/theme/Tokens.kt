package app.rinmado.palette.ui.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * 指示書 §6.3 の寸法トークン。ui/ 配下で使ってよい dp 値はここに定義したものだけ（tools/ui-lint.sh が検査する）。
 */
object Space {
    val xxs: Dp = 4.dp   // アイコンと文字の間
    val xs: Dp = 8.dp    // 行内の要素間
    val s: Dp = 12.dp    // カード内パディング（縦）
    val m: Dp = 16.dp    // 画面左右の余白、カード内パディング（横）
    val l: Dp = 24.dp    // セクション間
    val xl: Dp = 32.dp   // 画面上部の余白
}

object Size {
    val wide = 600.dp
    val compactHeight = 480.dp
    val layerBlur = 18.dp
    val zero: Dp = 0.dp
    val outline: Dp = 1.dp
    val badge: Dp = 16.dp
    val touch: Dp = 48.dp         // 最小タッチ領域
    val icon: Dp = 24.dp          // 標準アイコン
    val iconSmall: Dp = 20.dp     // Fn オーバーレイのアイコン
    val appIcon: Dp = 48.dp       // 検索結果 / おすすめのアプリアイコン
    val appIconLarge: Dp = 56.dp  // アプリ一覧のアイコン
    val noticeIcon: Dp = 32.dp    // 通知帯のアプリアイコン
    val cardIcon: Dp = 40.dp      // 通知カードのアプリアイコン
    val keyRowStandard: Dp = 48.dp
    val keyRowRoomy: Dp = 56.dp
    val compactHintMinimum: Dp = 10.dp
    val keyInset: Dp = 2.dp       // キーの見た目の隙間（タッチ境界は共有）
    val searchField: Dp = 56.dp
    val resultRow: Dp = 60.dp
    val settingRow: Dp = 64.dp
    val playerCard: Dp = 56.dp
    val inputPaneMinimum: Dp = 322.dp // 2ペイン時に入力側へ残す最小幅
    val sheetWidth: Dp = 480.dp
    val handle: Dp = 12.dp        // ウィジェット選択時のハンドル
    val indicator: Dp = 3.dp      // 選択中の結果行のインジケータ
    val selectionStroke: Dp = 2.dp
    val signalClock: Dp = 248.dp
    val clockDial: Dp = 160.dp
    val widgetMinimum: Dp = 144.dp // 8方向の48dpタッチ領域が重ならない最小辺
    val dialogContentHeight: Dp = 360.dp
    val settingsNavWidth: Dp = 264.dp
    val settingsStackedWidth: Dp = 400.dp
    val widgetPreviewHeight: Dp = 112.dp
    val calendarMonthWidth: Dp = 168.dp
    val calendarMonthHeight: Dp = 200.dp
    val calendarWeekWidth: Dp = 128.dp
    val calendarWeekHeight: Dp = 76.dp
    val widgetPreviewTall: Dp = 216.dp
    val widgetCatalogColumn: Dp = 148.dp
    val boardSwipeTravel: Dp = 64.dp
}

/** §7 の state layer と M3 の無効状態。 */
object Alpha {
    const val wallpaperPill = 0.85f
    const val scrim = 0.32f
    const val pressed = 0.12f
    const val disabled = 0.38f
}

/** 待ち時間は読み取り猶予であり、遷移時間（Motion.kt）とは区別する。 */
object Timing {
    const val deleteRepeatMillis = 70L // 現行Javaの⌫長押し間隔
    const val noticeAdvanceMillis = 6_000L
    const val noticeResumeMillis = 3_000L
    const val inlineMessageMillis = 4_000L
}

object Ratio {
    const val dismissThreshold = 0.35f
    const val widgetDragging = 1.03f
    const val clockTickOuter = 0.92f
    const val clockTickInner = 0.84f
    const val clockHourHand = 0.5f
    const val clockMinuteHand = 0.72f
    const val clockSecondHand = 0.8f
}

object LayoutRatio {
    const val letterKey = 1f
    const val functionKey = 1.45f
    const val spaceKey = 3.7f
}

object TypeMetric {
    val clock = 74.sp
    val clockLine = 78.sp
    val key = 21.sp
    val noSpacing = 0.sp
    val keyHint = 10.sp
    val keyHintLine = 1.15.em
    val date = 18.sp
    val clockLetterSpacing = (-0.04).em
}

/** ブランドのシード色（2026-12-22）。ダイナミックカラー非選択時の起点。 */
const val BRAND_SEED: Long = 0xFF174F95
