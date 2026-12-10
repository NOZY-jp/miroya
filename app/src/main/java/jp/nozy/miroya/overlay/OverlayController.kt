package jp.nozy.miroya.overlay

import jp.nozy.miroya.domain.Alarm

/**
 * オーバーレイ B の表示制御（仕様 §2・§3、AC2 / AC3 / AC8 / AC9 / AC11 / AC12）。
 *
 * - 許可されていてロック解除済みのときだけ、先頭 1 件を 1 つの窓に表示する。
 * - 同じ 1 件の再表示は内容の更新だけ。先頭が替わったら同じ窓の中身を差し替える（閉じて開き直さない）。
 * - 「停止」は表示中の 1 件だけの停止要求になる。
 * - 未許可・ロック中・表示失敗は例外にせず、B の経路を使えないものとして扱う（振動の判定にも伝わる）。
 */
class OverlayController(
    private val window: OverlayWindow,
    private val availability: OverlayAvailability,
    private val onStopRequested: (occurrenceId: String) -> Unit,
) : OverlayPresenter {

    private var shownOccurrenceId: String? = null
    private var showFailed = false

    /** いま B を出せるか。振動の可否判定（AC12）にも使う。 */
    fun canShowOverlay(): Boolean = availability.isOverlayAvailable() && !showFailed

    override suspend fun onActive(alarm: Alarm) {
        if (!availability.isOverlayAvailable()) {
            removeWindow()
            showFailed = false
            return
        }

        showFailed = false
        if (shownOccurrenceId == alarm.occurrenceId && window.isShowing) {
            window.update(alarm)
            return
        }
        if (window.isShowing) {
            window.update(alarm)
            shownOccurrenceId = alarm.occurrenceId
            return
        }

        val shown = window.show(alarm) { onStopRequested(alarm.occurrenceId) }
        if (shown) {
            shownOccurrenceId = alarm.occurrenceId
        } else {
            // 表示できなかった。B の経路は使えないものとして扱い、通知 A に任せる。
            showFailed = true
            removeWindow()
        }
    }

    override suspend fun hide(occurrenceId: String) {
        if (shownOccurrenceId != occurrenceId) return
        removeWindow()
    }

    private fun removeWindow() {
        if (window.isShowing) window.hide()
        shownOccurrenceId = null
    }
}
