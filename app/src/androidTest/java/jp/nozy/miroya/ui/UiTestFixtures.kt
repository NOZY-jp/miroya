package jp.nozy.miroya.ui

import jp.nozy.miroya.alarm.AlarmRequest
import jp.nozy.miroya.alarm.AlarmScheduler
import jp.nozy.miroya.alarm.AlarmScheduleCoordinator
import jp.nozy.miroya.alarm.AlarmClockGateway
import jp.nozy.miroya.alarm.FiringStopRequest
import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmOccurrence
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.domain.AlarmState
import jp.nozy.miroya.domain.FireOutcome
import jp.nozy.miroya.domain.StopOutcome
import jp.nozy.miroya.ui.action.AlarmEditActions
import jp.nozy.miroya.ui.action.AlarmListActions
import java.time.Instant

/**
 * AVD の画面テスト用の最小の組み立て。
 *
 * 画面は状態とコールバックだけを受け取るので、遷移の確認に必要な範囲だけを差し替える。
 */
class FakeAlarmRepository(alarms: List<Alarm> = emptyList()) : AlarmRepository {

    private val rows = LinkedHashMap<String, Alarm>()
    private val states = LinkedHashMap<String, AlarmState>()

    init {
        alarms.forEach { alarm ->
            rows[alarm.id] = alarm
            states[alarm.occurrenceId] = alarm.state
        }
    }

    override suspend fun listActive(): List<Alarm> =
        rows.values.filter { it.deletedAt == null }.map { it.copy(state = states[it.occurrenceId] ?: it.state) }
            .sortedBy { it.triggerAt }

    override suspend fun get(id: String): Alarm? = rows[id]?.let { it.copy(state = states[it.occurrenceId] ?: it.state) }

    override suspend fun save(alarm: Alarm, now: Instant) {
        rows[alarm.id] = alarm
        states.putIfAbsent(alarm.occurrenceId, alarm.state)
    }

    override suspend fun logicalDelete(id: String, now: Instant) {
        rows[id]?.let { rows[id] = it.copy(deletedAt = now) }
    }

    override suspend fun occurrence(occurrenceId: String): AlarmOccurrence? = null

    override suspend fun fire(occurrenceId: String, triggerAt: Instant, now: Instant): FireOutcome {
        states[occurrenceId] = AlarmState.FIRING
        return FireOutcome.FIRED
    }

    override suspend fun stop(occurrenceId: String, now: Instant): StopOutcome {
        states[occurrenceId] = AlarmState.STOPPED
        return StopOutcome.STOPPED
    }

    override suspend fun expire(occurrenceId: String, now: Instant): Boolean {
        states[occurrenceId] = AlarmState.EXPIRED
        return true
    }
}

class RecordingAlarmClockGateway : AlarmClockGateway {
    val scheduled = mutableListOf<AlarmRequest>()
    val cancelled = mutableListOf<AlarmRequest>()

    override fun canScheduleExactAlarms(): Boolean = true

    override fun setAlarmClock(request: AlarmRequest) {
        scheduled += request
    }

    override fun cancel(request: AlarmRequest) {
        cancelled += request
    }
}

fun testListActions(repository: AlarmRepository): AlarmListActions = AlarmListActions(
    repository = repository,
    scheduleCoordinator = AlarmScheduleCoordinator(
        repository = repository,
        scheduler = AlarmScheduler(RecordingAlarmClockGateway()),
    ),
    stopUseCase = FiringStopRequest { _, _ -> StopOutcome.STOPPED },
)

fun testEditActions(repository: AlarmRepository): AlarmEditActions = AlarmEditActions(
    repository = repository,
    scheduleCoordinator = AlarmScheduleCoordinator(
        repository = repository,
        scheduler = AlarmScheduler(RecordingAlarmClockGateway()),
    ),
)
