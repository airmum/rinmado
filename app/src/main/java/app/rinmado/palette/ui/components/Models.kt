/**
 * 表示専用データ。永続化、端末サービス、既存 Java ロジックには依存しない。
 * 判断: 日付・時刻・読み・通知本文は呼び出し元で整形・保護した値を渡す。
 * 判断: UI は状態を所有せず、イベントを受けた呼び出し元が copy で次の状態を渡す。
 */
package app.rinmado.palette.ui.components

import androidx.compose.ui.text.input.TextFieldValue

enum class ClockStyle { Light, Bold }

data class ClockDisplayState(
    val timeText: String = "7:42",
    val style: ClockStyle = ClockStyle.Light,
    val informationPane: Boolean = false,
    val showDate: Boolean = false,
    val showWeekday: Boolean = false,
    val dateText: String = "12月22日",
    val weekdayText: String = "火曜日",
)

enum class WidgetStatus { Normal, Selected, Dragging, Unavailable }
enum class ResizeHandle { TopLeft, Top, TopRight, Left, Right, BottomLeft, Bottom, BottomRight }

data class WidgetTileState(val label: String, val status: WidgetStatus = WidgetStatus.Normal)

enum class InlineMessageKind { Information, Warning }

/** id は同じ文面を再通知する時にも新しくする。本文消去は onTimeout を受けた側の責務。 */
data class InlineMessageData(val id: String, val text: String, val kind: InlineMessageKind = InlineMessageKind.Information)

data class AbcKeyState(
    val label: String,
    val contentDescription: String = label,
    val enabled: Boolean = true,
    val toggled: Boolean = false,
    val pressed: Boolean = false,
    val functionKey: Boolean = false,
    val enterKey: Boolean = false,
    val enterAction: EnterAction = EnterAction.Open,
    val fnVisible: Boolean = false,
    val assignmentLabel: String? = null,
)
enum class EnterAction {
    Idle, Pending, Unavailable, Open, AppInfo, SearchWeb, ChooseWeb;

    val acceptsPress get() = this != Idle && this != Unavailable
    val confirmed get() = acceptsPress && this != Pending
}
enum class AbcKeyboardMode { Letters, Symbols, Fn }
/** key は現行キーボードに対応する英大文字（例: W）。 */
data class FnAssignment(val key: String, val label: String)
data class AbcKeyboardState(
    val mode: AbcKeyboardMode = AbcKeyboardMode.Letters,
    val shift: Boolean = false,
    val roomy: Boolean = false,
    val haptics: Boolean = true,
    val enabled: Boolean = true,
    val assignments: List<FnAssignment> = emptyList(),
    val feel: Int = 1,
    val clearKeys: Boolean = false,
    val enterAction: EnterAction = EnterAction.Open,
    val webProvider: String? = null,
)
data class SearchFieldState(
    val value: TextFieldValue = TextFieldValue(),
    val deviceIme: Boolean = false,
    val matchedReading: String = "",
)
data class ResultRowState(
    val label: String,
    val selected: Boolean = false,
    val reading: String = "",
    val matchStart: Int = 0,
    val matchEnd: Int = 0,
    val alias: String? = null,
    val failureMessage: String? = null,
    val enabled: Boolean = true,
    val retry: Boolean = false,
    val actionLabel: String = "開く",
    val detail: String = "",
)
data class AppTileState(
    val label: String,
    val badgeCount: Int = 0,
    val pressed: Boolean = false,
)


/** アプリ別設定を適用した表示専用値。未加工の通知や PendingIntent は渡さない。 */
data class NoticeData(
    val id: String,
    val appName: String,
    val timeLabel: String,
    val title: String,
    val summary: String,
    val body: String,
    val bodyHidden: Boolean = false,
    val dismissible: Boolean = true,
) {
    override fun toString() = "NoticeData"
}

/**
 * 呼び出し側が保持する巡回状態。時刻は SystemClock.uptimeMillis() の単調増加時計。
 * 外側でのタッチも lastTouchUptimeMillis と revision を更新し、押下中は interactionActive を立てる。
 * 新着ごとに generation を変更して NoticeStrip に渡す。通知は新着順、id は一意とする。
 */
data class NoticeStripState(
    val generation: Long,
    val index: Int = 0,
    val cycleComplete: Boolean = false,
    val lastTouchUptimeMillis: Long? = null,
    val interactionActive: Boolean = false,
    val revision: Long = 0,
)

internal fun NoticeStripState.advance(count: Int): NoticeStripState {
    if (count < 2 || cycleComplete || interactionActive) return this
    val next = (index + 1) % count
    return copy(index = next, cycleComplete = next == 0, revision = revision + 1)
}

/** dragFraction はカード幅に対する変位。消去後の永続処理・取り消しは呼び出し側が扱う。 */
data class NoticeCardState(
    val expanded: Boolean = false,
    val dragFraction: Float = 0f,
)


enum class SettingRowKind { Plain, Toggle, Choice }

data class SettingItem(
    val title: String,
    val description: String = "",
    val kind: SettingRowKind = SettingRowKind.Plain,
    val value: String = "",
    val checked: Boolean = false,
    val enabled: Boolean = true,
)

enum class ChoiceMode { Single, Multiple }

data class ChoiceOption(
    val id: String,
    val label: String,
    val description: String = "",
    val enabled: Boolean = true,
)
