package jp.nozy.miroya.vibration

/** 端末のモード（仕様 §5.2）。 */
enum class VibrationMode {
    /** 通常。 */
    NORMAL,

    /** バイブのみ。 */
    VIBRATE,

    /** サイレント。 */
    SILENT,

    /** 通知を遮断する設定（DND）。 */
    DO_NOT_DISTURB,
}

/**
 * 振動してよいかを決める材料。
 *
 * 経路の可否（通知 A / オーバーレイ B）と端末側の設定をまとめて渡す。判定は [VibrationPolicy] に集約する。
 */
data class VibrationAvailability(
    val hasVibrator: Boolean = true,
    val mode: VibrationMode = VibrationMode.NORMAL,
    /** 端末の振動設定（通常・サイレントで参照する）。 */
    val deviceVibrationEnabled: Boolean = true,
    /** DND の設定が振動を許可しているか。 */
    val dndAllowsVibration: Boolean = true,
    /** 通知 A が使えるか（通知権限・チャンネル有効）。 */
    val notificationPathAvailable: Boolean = true,
    /** オーバーレイ B が使えるか（重ね表示の許可と前面アプリ）。 */
    val overlayPathAvailable: Boolean = false,
)

/** 現在の端末状態を読み出す入り口。 */
fun interface VibrationAvailabilitySource {
    fun current(): VibrationAvailability
}

/** 振動させる対象（1 回分の予約と、そのアラームの振動スイッチ）。 */
data class VibrationTarget(
    val occurrenceId: String,
    val vibrateNotification: Boolean = true,
    val vibrateOverlay: Boolean = true,
)

/**
 * 振動の可否（仕様 §5.1・§5.2、AC12 / AC15）。
 *
 * 利用できる経路のうち、対応するスイッチが ON のものが 1 つ以上あるときだけ振動する。
 */
object VibrationPolicy {

    fun allows(target: VibrationTarget, availability: VibrationAvailability): Boolean {
        if (!availability.hasVibrator) return false

        val notificationRoute = availability.notificationPathAvailable && target.vibrateNotification
        val overlayRoute = availability.overlayPathAvailable && target.vibrateOverlay
        if (!notificationRoute && !overlayRoute) return false

        return when (availability.mode) {
            VibrationMode.NORMAL -> availability.deviceVibrationEnabled
            VibrationMode.VIBRATE -> true
            VibrationMode.SILENT -> availability.deviceVibrationEnabled
            VibrationMode.DO_NOT_DISTURB -> availability.dndAllowsVibration && availability.deviceVibrationEnabled
        }
    }
}
