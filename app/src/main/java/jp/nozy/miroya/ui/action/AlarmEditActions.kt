package jp.nozy.miroya.ui.action

import jp.nozy.miroya.alarm.AlarmScheduleCoordinator
import jp.nozy.miroya.alarm.ScheduleResult
import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.ui.model.AlarmEditDraft
import jp.nozy.miroya.ui.model.EditPreview
import jp.nozy.miroya.ui.model.EditResult
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** S2 の保存結果。 */
sealed interface SaveResult {
    data class Saved(val alarm: Alarm, val schedule: ScheduleResult) : SaveResult

    /** 夏時間でその時刻が存在しない。選び直しを案内する。 */
    data class NonexistentTime(val suggestedTime: LocalTime) : SaveResult
}

/**
 * S2 の読み込み・保存・削除（仕様 §1・§4、AC6 / AC12 / AC16 / AC17）。
 *
 * 予約の登録・取消は [AlarmScheduleCoordinator] に任せ、画面は保存前後を渡すだけでよい。
 */
class AlarmEditActions(
    private val repository: AlarmRepository,
    private val scheduleCoordinator: AlarmScheduleCoordinator,
) {

    suspend fun load(id: String): Alarm? = repository.get(id)

    /** 保存前の発火日時（画面に出す）。 */
    fun preview(now: Instant, zone: ZoneId, draft: AlarmEditDraft): EditPreview = draft.preview(now, zone)

    suspend fun save(
        before: Alarm?,
        draft: AlarmEditDraft,
        now: Instant,
        zone: ZoneId,
    ): SaveResult = when (val result = draft.toAlarm(before, now, zone)) {
        is EditResult.NonexistentTime -> SaveResult.NonexistentTime(result.suggestedTime)
        is EditResult.Ready -> SaveResult.Saved(result.alarm, scheduleCoordinator.save(before, result.alarm, now))
    }

    /** 論理削除（AC16）。確認ダイアログは画面側で出す。 */
    suspend fun delete(alarm: Alarm, now: Instant) = scheduleCoordinator.delete(alarm, now)
}
