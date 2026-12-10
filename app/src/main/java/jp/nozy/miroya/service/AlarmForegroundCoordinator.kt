package jp.nozy.miroya.service

import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.notification.AlarmNotifier
import jp.nozy.miroya.overlay.OverlayPresenter
import jp.nozy.miroya.vibration.VibrationController
import jp.nozy.miroya.vibration.VibrationTarget

/** 発火中だけ動く前面サービスの制御。 */
interface ForegroundServiceController {
    fun start()

    fun stop()
}

/**
 * 発火後の処理（通知 A・オーバーレイ B・振動・前面サービス）の実装（仕様 §2・§3・§4、AC1 / AC8 / AC11）。
 *
 * - 発火した全件に通知 A を出し、発火中は前面サービスで画面から独立して維持する。
 * - オーバーレイ B と振動は、キューの先頭 1 件だけに向ける。
 * - 先頭を止めると次の 1 件が昇格し、その時点で初回の振動を再生する。
 * - 停止は通知の取消・表示の終了・振動の停止・サービス終了まで同じ経路で行う。
 */
class AlarmForegroundCoordinator(
    private val repository: AlarmRepository,
    private val notifier: AlarmNotifier,
    private val service: ForegroundServiceController,
    private val overlay: OverlayPresenter,
    private val vibration: VibrationController,
    private val queue: AlarmFireQueue = AlarmFireQueue(),
) : jp.nozy.miroya.alarm.AlarmFireCoordinator {

    /** オーバーレイ B と振動の対象になっているアラーム。 */
    val active: Alarm?
        get() = queue.active?.alarm

    /** 通知 A は出ているが待機中のアラーム。 */
    val waiting: List<Alarm>
        get() = queue.waiting.map { it.alarm }

    override suspend fun onFired(alarm: Alarm) {
        val wasEmpty = queue.isEmpty()
        val registeredAt = repository.occurrence(alarm.occurrenceId)?.createdAt ?: alarm.updatedAt
        val change = queue.add(FiringItem(alarm, registeredAt))

        notifier.post(alarm)
        if (wasEmpty) service.start()

        // 既に先頭がいる状態で、それより前の 1 件が届いて先頭が入れ替わった場合（同時発火の到着順逆転）は、
        // 同じ発火バッチの振動を再開しない（AC8 / AC14）。
        if (!wasEmpty && change is ActiveChange.Promoted) {
            overlay.onActive(change.item.alarm)
            vibration.onActiveInserted(change.item.alarm.toVibrationTarget())
        } else {
            apply(change)
        }
    }

    /**
     * 1 件の後始末（§2・§3）。通知を取り消し、先頭なら次の 1 件へ移す。
     *
     * 何度呼んでも状態は同じ（AC3）。通知の取消は毎回同じ結果になるので、対象が既にキューに無くても実行する。
     */
    suspend fun stop(occurrenceId: String) {
        val wasQueued = queue.contains(occurrenceId)
        notifier.cancel(occurrenceId)

        val change = queue.remove(occurrenceId)
        apply(change)

        if (wasQueued && queue.isEmpty()) service.stop()
    }

    /**
     * いまの先頭を表示し直す（ロック解除や設定変更のあと）。
     *
     * 振動は触らない。再表示で振動が増えないようにするため（AC14）。
     */
    suspend fun refreshActive() {
        val alarm = queue.active?.alarm ?: return
        overlay.onActive(alarm)
    }

    private suspend fun apply(change: ActiveChange) {
        when (change) {
            is ActiveChange.Promoted -> {
                // 先頭の入れ替えは同じ窓の中身を差し替える（閉じて開き直さない）。
                val alarm = change.item.alarm
                overlay.onActive(alarm)
                vibration.onActiveChanged(alarm.toVibrationTarget())
            }

            is ActiveChange.Cleared -> {
                change.previousOccurrenceId?.let { overlay.hide(it) }
                vibration.onActiveChanged(null)
            }

            ActiveChange.Unchanged -> Unit
        }
    }

    private fun jp.nozy.miroya.domain.Alarm.toVibrationTarget(): VibrationTarget = VibrationTarget(
        occurrenceId = occurrenceId,
        vibrateNotification = vibrateNotification,
        vibrateOverlay = vibrateOverlay,
    )
}
