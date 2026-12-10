package jp.nozy.miroya.overlay

import jp.nozy.miroya.domain.Alarm

/** テスト用のオーバーレイ窓。表示・更新・除去の呼び出しを記録する。 */
class FakeOverlayWindow(
    var showResult: Boolean = true,
) : OverlayWindow {

    val events = mutableListOf<String>()
    val shown = mutableListOf<Alarm>()

    /** 表示中のアラーム。窓が無ければ null。 */
    var current: Alarm? = null
        private set

    var stopCallbacks = 0
        private set

    /** 直近の [show] に渡された停止コールバック。 */
    var lastOnStop: (() -> Unit)? = null
        private set

    override val isShowing: Boolean
        get() = current != null

    override fun show(alarm: Alarm, onStop: () -> Unit): Boolean {
        events += "show:${alarm.occurrenceId}"
        if (!showResult) return false
        shown += alarm
        current = alarm
        stopCallbacks = 0
        lastOnStop = onStop
        return true
    }

    override fun update(alarm: Alarm) {
        events += "update:${alarm.occurrenceId}"
        if (current != null) current = alarm
    }

    override fun hide() {
        events += "hide"
        current = null
    }

    /** 停止ボタンが押されたことにする。 */
    fun pressStop() {
        stopCallbacks += 1
        lastOnStop?.invoke()
    }
}

/** テスト用のオーバーレイ可否。 */
class FakeOverlayAvailability(var available: Boolean = true) : OverlayAvailability {
    override fun isOverlayAvailable(): Boolean = available
}
