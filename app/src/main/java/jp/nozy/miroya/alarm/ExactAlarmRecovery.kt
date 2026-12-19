package jp.nozy.miroya.alarm

import java.time.Instant

/**
 * 起動時と、正確なアラームの許可が戻ったときの復元（仕様 §1・§6、AC4 / AC6）。
 *
 * 初回チェックは許可状態に関係なく [restore] を呼ぶ。未許可でも期限切れへの更新は必要で、
 * 未来分の予約登録だけを [AlarmRestorer] 側が未許可としてブロックする。
 * 同じ状態が続く間は何もしないので、画面復帰のたびに予約を登録し直すことはない。
 */
class ExactAlarmRecovery(private val restore: suspend (Instant) -> RestoreReport) {

    private var lastGranted: Boolean? = null

    suspend fun onResume(exactAlarmGranted: Boolean, now: Instant): RestoreReport? {
        val previous = lastGranted
        lastGranted = exactAlarmGranted
        val shouldRestore = previous == null || (previous == false && exactAlarmGranted)
        if (!shouldRestore) return null
        return restore(now)
    }
}
