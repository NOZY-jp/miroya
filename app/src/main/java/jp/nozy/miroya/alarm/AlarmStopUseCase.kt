package jp.nozy.miroya.alarm

import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.domain.AlarmState
import jp.nozy.miroya.domain.StopOutcome
import jp.nozy.miroya.service.AlarmForegroundCoordinator
import java.time.Instant

/** 停止要求の入り口。画面から 1 件だけ止めるときに使う（AC2 / AC9）。 */
fun interface FiringStopRequest {
    suspend fun stop(occurrenceId: String, now: Instant): StopOutcome
}

/**
 * 発火中のアラームを止めるときの入り口（§3）。
 *
 * 通知の「停止」、オーバーレイ B の「停止」(#6)、発火中の無効化・削除が同じ道を通る。
 */
fun interface FiringStop {
    /** 発火中なら停止する。発火中でなければ何もしない。 */
    suspend fun stopIfFiring(occurrenceId: String, now: Instant): Boolean

    companion object {
        /** 何もしない既定（画面や保存の経路から使う）。 */
        val None: FiringStop = FiringStop { _, _ -> false }
    }
}

/**
 * 停止の実処理（仕様 §2・§3、AC3 / AC11）。
 *
 * 状態を `STOPPED` にし、その 1 件の通知と表示を終了させ、振動と次回の予定を取り消す。
 * 同じ停止が複数回来ても結果は同じ。
 */
class AlarmStopUseCase(
    private val repository: AlarmRepository,
    private val coordinator: AlarmForegroundCoordinator,
) : FiringStop, FiringStopRequest {

    override suspend fun stop(occurrenceId: String, now: Instant): StopOutcome {
        val outcome = repository.stop(occurrenceId, now)
        coordinator.stop(occurrenceId)
        return outcome
    }

    override suspend fun stopIfFiring(occurrenceId: String, now: Instant): Boolean {
        if (repository.occurrence(occurrenceId)?.state != AlarmState.FIRING) return false
        stop(occurrenceId, now)
        return true
    }
}
