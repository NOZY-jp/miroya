package jp.nozy.miroya.ui.action

import jp.nozy.miroya.alarm.AlarmScheduleCoordinator
import jp.nozy.miroya.alarm.FiringStopRequest
import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.domain.AlarmRules
import jp.nozy.miroya.domain.EnableAgainResult
import java.time.Instant

/** 一覧のスイッチ操作の結果。 */
sealed interface ToggleResult {
    data class Applied(val alarm: Alarm) : ToggleResult

    /** 発火日時が過ぎている・停止済み。編集画面で明示的に再予約する（AC10）。 */
    data object NeedsReschedule : ToggleResult
}

/**
 * S1 の操作（仕様 §1・§4、AC2 / AC3 / AC9 / AC10）。
 *
 * 有効・無効の切替は一覧に留まったまま行い、発火前なら同じ発火日時・`occurrence_id` を維持する。
 */
class AlarmListActions(
    private val repository: AlarmRepository,
    private val scheduleCoordinator: AlarmScheduleCoordinator,
    private val stopUseCase: FiringStopRequest,
) {

    suspend fun load(): List<Alarm> = repository.listActive()

    suspend fun setEnabled(alarm: Alarm, enabled: Boolean, now: Instant): ToggleResult {
        if (!enabled) {
            val disabled = AlarmRules.disabled(alarm, now)
            scheduleCoordinator.save(alarm, disabled, now)
            return ToggleResult.Applied(disabled)
        }

        return when (val result = AlarmRules.enableAgain(alarm, now)) {
            is EnableAgainResult.Enabled -> {
                scheduleCoordinator.save(alarm, result.alarm, now)
                ToggleResult.Applied(result.alarm)
            }

            EnableAgainResult.NeedsReschedule, EnableAgainResult.Deleted -> ToggleResult.NeedsReschedule
        }
    }

    /** 発火中の 1 件を一覧から止める（AC2 / AC9）。 */
    suspend fun stop(occurrenceId: String, now: Instant) {
        stopUseCase.stop(occurrenceId, now)
    }
}
