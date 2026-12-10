package jp.nozy.miroya.overlay

import jp.nozy.miroya.domain.Alarm

/**
 * オーバーレイ B（重ね表示）の境界。**#6 で実装する**。
 *
 * #5 では「発火中の先頭 1 件」を伝える口だけを用意し、表示は行わない。
 * 振動の可否は [OverlayAvailability] から別に判定する。
 */
interface OverlayPresenter {
    /** 発火中の先頭 1 件を表示する。 */
    suspend fun onActive(alarm: Alarm)

    /** 表示を終える。 */
    suspend fun hide(occurrenceId: String)
}

/** #6 実装までの既定。[OverlayPresenter] の呼び出しを捨てる。 */
object NoOpOverlayPresenter : OverlayPresenter {
    override suspend fun onActive(alarm: Alarm) = Unit

    override suspend fun hide(occurrenceId: String) = Unit
}

/** 重ね表示が使えるか（権限と前面アプリの状態）。 */
fun interface OverlayAvailability {
    fun isOverlayAvailable(): Boolean
}
