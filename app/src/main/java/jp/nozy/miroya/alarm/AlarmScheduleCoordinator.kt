package jp.nozy.miroya.alarm

import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRepository
import java.time.Instant

/**
 * 保存・削除と OS の予約を一致させる入り口。
 *
 * 画面（#6）は「保存前に読み込んだアラーム」と「保存後のアラーム」を渡すだけでよい。
 * 発火日時が変わって `occurrence_id` が変わったときは、旧予約を取り消してから新しい予約を登録する。
 */
class AlarmScheduleCoordinator(
    private val repository: AlarmRepository,
    private val scheduler: AlarmScheduler,
) {

    /**
     * [after] を保存し、OS の予約を [after] に合わせる。
     *
     * [before] は保存前のアラーム（新規なら null）。`occurrence_id` が変わっていれば旧予約を取り消す。
     */
    suspend fun save(before: Alarm?, after: Alarm, now: Instant): ScheduleResult {
        if (before != null && before.occurrenceId != after.occurrenceId) {
            scheduler.cancel(before)
        }
        repository.save(after, now)
        return scheduler.schedule(after, now)
    }

    /** 論理削除と OS の予約の取消（AC16）。 */
    suspend fun delete(alarm: Alarm, now: Instant) {
        scheduler.cancel(alarm)
        repository.logicalDelete(alarm.id, now)
    }
}
