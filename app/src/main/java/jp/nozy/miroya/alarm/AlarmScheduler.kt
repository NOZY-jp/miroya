package jp.nozy.miroya.alarm

import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmState
import java.time.Instant

/** [AlarmScheduler.schedule] の結果。 */
sealed interface ScheduleResult {
    /** OS に正確な予約を登録した。 */
    data class Scheduled(val request: AlarmRequest) : ScheduleResult

    /**
     * 正確なアラーム（`SCHEDULE_EXACT_ALARM`）が未許可。アラームは保存されているが予約はできていない。
     * 画面では「予約できていません」として扱う（AC6）。
     */
    data class ExactAlarmNotAllowed(val request: AlarmRequest) : ScheduleResult

    /** 予約の対象外（無効・論理削除・未発火以外・発火日時が過去）。必要なら取消だけ行った。 */
    data object Skipped : ScheduleResult
}

/**
 * 単発予約を OS に登録・取消する（仕様 v0.1 §4・§6、AC1 / AC6 / AC7）。
 *
 * - 正確な予約は `setAlarmClock` で登録する。
 * - `SCHEDULE_EXACT_ALARM` が未許可なら登録せず [ScheduleResult.ExactAlarmNotAllowed] を返す（例外にしない、保存は妨げない）。
 * - 無効化・削除・発火日時変更では旧 `occurrence_id` の予約を取り消す。
 * - 電池最適化の除外は要求しない。
 */
class AlarmScheduler(private val gateway: AlarmClockGateway) {

    fun schedule(alarm: Alarm, now: Instant): ScheduleResult {
        val request = alarm.toRequest()

        val schedulable = alarm.deletedAt == null &&
            alarm.enabled &&
            alarm.state == AlarmState.PENDING &&
            alarm.triggerAt.isAfter(now)

        if (!schedulable) {
            // 古い登録が残っていても発火しないように、同じ予約は必ず取り消す。
            gateway.cancel(request)
            return ScheduleResult.Skipped
        }

        if (!gateway.canScheduleExactAlarms()) {
            return ScheduleResult.ExactAlarmNotAllowed(request)
        }

        gateway.setAlarmClock(request)
        return ScheduleResult.Scheduled(request)
    }

    fun cancel(alarm: Alarm) {
        gateway.cancel(alarm.toRequest())
    }

    private fun Alarm.toRequest(): AlarmRequest = AlarmRequest(
        alarmId = id,
        occurrenceId = occurrenceId,
        triggerAt = triggerAt,
        label = label,
    )
}
