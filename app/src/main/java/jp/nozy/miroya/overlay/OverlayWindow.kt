package jp.nozy.miroya.overlay

import jp.nozy.miroya.domain.Alarm

/**
 * オーバーレイ B の窓（1 つだけ）。
 *
 * 表示の可否や積み増しの防止は [OverlayController] が決め、ここは実際の表示だけを担う。
 */
interface OverlayWindow {
    val isShowing: Boolean

    /** 表示する。OS が拒否したら false（例外にしない）。 */
    fun show(alarm: Alarm, onStop: () -> Unit): Boolean

    /** 表示中の内容を差し替える。 */
    fun update(alarm: Alarm)

    fun hide()
}
