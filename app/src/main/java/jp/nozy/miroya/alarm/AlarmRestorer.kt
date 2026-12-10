package jp.nozy.miroya.alarm

import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.domain.AlarmState
import java.time.Instant

/** [AlarmRestorer.restore] の結果。 */
data class RestoreReport(
    /** あらためて予約を登録した件数。 */
    val scheduled: Int = 0,
    /** 発火せずに期限を過ぎたため期限切れにした件数。 */
    val expired: Int = 0,
    /** 正確なアラームが未許可で登録できなかった件数（AC6: 許可が戻ったら復元する）。 */
    val blockedByPermission: Int = 0,
    /** 対象外として触らなかった件数（無効・停止済み・期限切れ・発火中）。 */
    val skipped: Int = 0,
)

/**
 * 再起動・権限回復・アプリ復帰のときに予約を復元する（AC3 / AC4 / AC6）。
 *
 * - `PENDING` かつ有効・未来の発火日時: 予約を 1 回だけ再登録する。
 * - `PENDING` のまま発火日時を過ぎた: `EXPIRED` にし、遅れて発火させない。
 * - `FIRING` のまま再起動した: 再発火させない（触らない）。
 * - 無効・停止済み・期限切れ・論理削除: 何もしない。
 */
class AlarmRestorer(
    private val repository: AlarmRepository,
    private val scheduler: AlarmScheduler,
) {

    suspend fun restore(now: Instant): RestoreReport {
        var scheduled = 0
        var expired = 0
        var blocked = 0
        var skipped = 0

        // 論理削除済みは listActive に含まれない（AC16）。
        for (alarm in repository.listActive()) {
            if (!alarm.enabled) {
                skipped++
                continue
            }

            when (alarm.state) {
                AlarmState.PENDING -> {
                    if (!alarm.triggerAt.isAfter(now)) {
                        repository.expire(alarm.occurrenceId, now)
                        expired++
                        continue
                    }
                    when (scheduler.schedule(alarm, now)) {
                        is ScheduleResult.Scheduled -> scheduled++
                        is ScheduleResult.ExactAlarmNotAllowed -> blocked++
                        ScheduleResult.Skipped -> skipped++
                    }
                }

                // 発火中に再起動した項目は再発火させない。停止済み・期限切れも触らない。
                AlarmState.FIRING, AlarmState.STOPPED, AlarmState.EXPIRED -> skipped++
            }
        }

        return RestoreReport(
            scheduled = scheduled,
            expired = expired,
            blockedByPermission = blocked,
            skipped = skipped,
        )
    }
}
