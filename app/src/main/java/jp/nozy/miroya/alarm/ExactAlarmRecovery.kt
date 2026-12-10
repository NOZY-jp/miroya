package jp.nozy.miroya.alarm

import java.time.Instant

/**
 * 正確なアラームの許可が戻ったときの復元（仕様 §1・§6、AC6）。
 *
 * 初回と、未許可から許可に変わったときだけ [restore] を呼ぶ。同じ状態が続く間は何もしないので、
 * 画面復帰のたびに予約を登録し直すことはない（同じ予約は置き換わるが、無駄な登録を避ける）。
 */
class ExactAlarmRecovery(private val restore: suspend (Instant) -> RestoreReport) {

    private var lastGranted: Boolean? = null

    suspend fun onResume(exactAlarmGranted: Boolean, now: Instant): RestoreReport? {
        val previous = lastGranted
        lastGranted = exactAlarmGranted
        if (!exactAlarmGranted || previous == true) return null
        return restore(now)
    }
}
