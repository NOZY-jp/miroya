package jp.nozy.miroya.overlay

import jp.nozy.miroya.domain.Alarm
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * オーバーレイ B の見た目（仕様 §2、AC2）。
 *
 * 実際の View を作らずに決めておくことで、暗色半透明・時刻の大きさ・停止ボタンの高さといった
 * 画面の規則を単体テストで固定できるようにする。
 */
data class OverlayContent(
    val timeText: String,
    val label: String,
    /** 時刻の文字サイズ（sp）。画面幅の約 1/3。 */
    val timeTextSizeSp: Float,
    val stopButtonHeightDp: Int,
    val backgroundColor: Int,
    /** ステータスバーは隠さない（v0.1）。 */
    val hidesStatusBar: Boolean,
    /** 戻るキーでは閉じない（AC2 / AC3）。 */
    val dismissOnBack: Boolean,
    /** 外側タップでは閉じない（AC2 / AC3）。 */
    val dismissOnOutsideTouch: Boolean,
)

object OverlayDesign {

    /** 時刻の文字サイズは画面幅の約 1/3（仕様 §2）。 */
    const val TIME_TEXT_WIDTH_FRACTION: Float = 1f / 3f

    /** 「停止」の高さの下限（仕様 §2 は 64dp 以上）。 */
    const val STOP_BUTTON_HEIGHT_DP: Int = 64

    /** 背景は暗色の半透明。 */
    const val BACKGROUND_ALPHA: Int = 0xCC
    const val BACKGROUND_RGB: Int = 0x101014

    val BACKGROUND_COLOR: Int = (BACKGROUND_ALPHA shl 24) or BACKGROUND_RGB

    private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm")

    fun content(
        alarm: Alarm,
        screenWidthDp: Int,
        fallbackLabel: String,
        zone: ZoneId = ZoneId.systemDefault(),
    ): OverlayContent = OverlayContent(
        timeText = TIME_FORMAT.format(alarm.triggerAt.atZone(zone)),
        label = alarm.label.ifBlank { fallbackLabel },
        timeTextSizeSp = screenWidthDp * TIME_TEXT_WIDTH_FRACTION,
        stopButtonHeightDp = STOP_BUTTON_HEIGHT_DP,
        backgroundColor = BACKGROUND_COLOR,
        hidesStatusBar = false,
        dismissOnBack = false,
        dismissOnOutsideTouch = false,
    )
}
