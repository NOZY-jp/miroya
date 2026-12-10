package jp.nozy.miroya.alarm

import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.domain.FireOutcome
import java.time.Instant

/**
 * 発火後の処理（通知 A・オーバーレイ B・振動）への境界。
 *
 * #5 で実装を接続する。ここでは「発火が確定したアラーム」を渡すだけで、表示や振動は行わない。
 */
interface AlarmFireCoordinator {
    /** 発火が確定した（`PENDING` → `FIRING` に遷移した）アラーム。 */
    suspend fun onFired(alarm: Alarm)
}

/** #5 で実装を差し込むまでの既定。[AlarmFireUseCase] の遷移だけを動かす。 */
object NoOpAlarmFireCoordinator : AlarmFireCoordinator {
    override suspend fun onFired(alarm: Alarm) = Unit
}

/** [AlarmFireUseCase.onAlarmFired] の結果。 */
sealed interface FireHandling {
    /** 発火した。コーディネーターへ引き渡した。 */
    data class Fired(val alarm: Alarm) : FireHandling

    /** 照合に合わず何もしなかった（無効・削除・旧予約・日時不一致・既発火・停止済み）。 */
    data class Ignored(val outcome: FireOutcome) : FireHandling
}

/**
 * 発火通知（レシーバー）の中身を DB の最新状態と照合し、合致したときだけ 1 度だけ発火させる
 * （仕様 §4.1、AC3 / AC10 / AC17）。
 */
class AlarmFireUseCase(
    private val repository: AlarmRepository,
    private val coordinator: AlarmFireCoordinator,
) {

    suspend fun onAlarmFired(
        alarmId: String,
        occurrenceId: String,
        triggerAt: Instant,
        now: Instant,
    ): FireHandling {
        // 予約が別のアラームのものなら無視する。
        val occurrence = repository.occurrence(occurrenceId) ?: return FireHandling.Ignored(FireOutcome.STALE)
        if (occurrence.alarmId != alarmId) return FireHandling.Ignored(FireOutcome.STALE)

        val outcome = repository.fire(occurrenceId, triggerAt, now)
        if (outcome != FireOutcome.FIRED) return FireHandling.Ignored(outcome)

        val fired = repository.get(alarmId) ?: return FireHandling.Ignored(FireOutcome.STALE)
        coordinator.onFired(fired)
        return FireHandling.Fired(fired)
    }
}
