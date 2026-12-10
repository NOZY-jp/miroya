package jp.nozy.miroya.ui.action

import jp.nozy.miroya.alarm.AlarmScheduler
import jp.nozy.miroya.alarm.AlarmScheduleCoordinator
import jp.nozy.miroya.alarm.AlarmStopUseCase
import jp.nozy.miroya.alarm.FakeAlarmClockGateway
import jp.nozy.miroya.alarm.FiringStop
import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.domain.AlarmState
import jp.nozy.miroya.domain.InMemoryAlarmStorage
import jp.nozy.miroya.service.AlarmPresentationHarness
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * S1 のスイッチと停止（仕様 §1・§4、AC2 / AC3 / AC9 / AC10）。
 */
class AlarmListActionsTest {

    private val zone = ZoneId.of("Asia/Tokyo")
    private val now = Instant.parse("2026-12-10T00:00:00Z")

    private lateinit var repository: AlarmRepository
    private lateinit var gateway: FakeAlarmClockGateway
    private lateinit var harness: AlarmPresentationHarness
    private lateinit var actions: AlarmListActions

    @Before
    fun setUp() {
        repository = AlarmRepository.create(InMemoryAlarmStorage())
        gateway = FakeAlarmClockGateway()
        harness = AlarmPresentationHarness(repository)
        val stop = AlarmStopUseCase(repository, harness.coordinator)
        val coordinator = AlarmScheduleCoordinator(repository, AlarmScheduler(gateway), stop)
        actions = AlarmListActions(repository, coordinator, stop)
    }

    private fun alarm(
        id: String,
        triggerAt: Instant,
        enabled: Boolean = true,
        state: AlarmState = AlarmState.PENDING,
    ) = Alarm(
        id = "alarm-$id",
        occurrenceId = "occ-$id",
        triggerAt = triggerAt,
        timeZone = zone,
        enabled = enabled,
        state = state,
    )

    @Test
    fun loadsTheAlarmsInOrder() = runBlocking {
        repository.save(alarm("b", Instant.parse("2026-12-11T03:00:00Z")), now)
        repository.save(alarm("a", Instant.parse("2026-12-10T03:00:00Z")), now)

        assertEquals(listOf("occ-a", "occ-b"), actions.load().map { it.occurrenceId })
    }

    @Test
    fun disablesAnAlarmWithoutLeavingTheList() = runBlocking {
        // AC10: 発火前の無効化で発火しない。
        val target = alarm("a", Instant.parse("2026-12-10T03:00:00Z"))
        repository.save(target, now)
        AlarmScheduler(gateway).schedule(target, now)

        val result = actions.setEnabled(target, enabled = false, now = now)

        assertEquals(ToggleResult.Applied::class, result::class)
        assertFalse(repository.get("alarm-a")!!.enabled)
        assertTrue(gateway.scheduled.isEmpty())
    }

    @Test
    fun reEnablesBeforeTheTriggerWithTheSameSchedule() = runBlocking {
        // AC10: 元の日時より前に再有効化すると同じ日時に発火する。
        val target = alarm("a", Instant.parse("2026-12-10T03:00:00Z"), enabled = false)
        repository.save(target, now)

        actions.setEnabled(target, enabled = true, now = now)

        val saved = repository.get("alarm-a")!!
        assertTrue(saved.enabled)
        assertEquals("occ-a", saved.occurrenceId)
        assertEquals(target.triggerAt, saved.triggerAt)
        assertEquals(target.triggerAt, gateway.scheduled["occ-a"]?.triggerAt)
    }

    @Test
    fun asksForReschedulingWhenTheTriggerHasPassed() = runBlocking {
        // AC10: 日時が過ぎていれば編集から明示的に再予約する。
        val target = alarm("a", Instant.parse("2026-12-09T03:00:00Z"), enabled = false)
        repository.save(target, now)

        assertEquals(ToggleResult.NeedsReschedule, actions.setEnabled(target, enabled = true, now = now))
        assertFalse(repository.get("alarm-a")!!.enabled)
    }

    @Test
    fun asksForReschedulingForAStoppedAlarm() = runBlocking {
        val target = alarm("a", Instant.parse("2026-12-10T03:00:00Z"), enabled = false, state = AlarmState.STOPPED)
        repository.save(target, now)

        assertEquals(ToggleResult.NeedsReschedule, actions.setEnabled(target, enabled = true, now = now))
    }

    @Test
    fun stopsAFiringAlarmFromTheList() = runBlocking {
        // AC2 / AC9: 一覧からも止められる。
        val target = alarm("a", now, state = AlarmState.PENDING)
        repository.save(target, now)
        repository.fire("occ-a", target.triggerAt, now)

        actions.stop("occ-a", now)

        assertEquals(AlarmState.STOPPED, repository.get("alarm-a")!!.state)
        assertEquals(listOf("occ-a"), harness.notifier.cancelled)
    }
}
