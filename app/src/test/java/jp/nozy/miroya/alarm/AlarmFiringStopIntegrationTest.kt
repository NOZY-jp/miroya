package jp.nozy.miroya.alarm

import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.domain.AlarmState
import jp.nozy.miroya.domain.InMemoryAlarmStorage
import jp.nozy.miroya.service.AlarmPresentationHarness
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * 発火中の無効化・削除も同じ停止処理を通す（§3）。
 *
 * 画面（#6）が保存・削除を呼ぶだけで、通知・表示・振動の後始末まで到達することを固定する。
 */
class AlarmFiringStopIntegrationTest {

    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val now = Instant.parse("2026-12-10T00:00:00Z")
    private val gateway = FakeAlarmClockGateway()
    private lateinit var repository: AlarmRepository
    private lateinit var harness: AlarmPresentationHarness
    private lateinit var stopUseCase: AlarmStopUseCase
    private lateinit var coordinator: AlarmScheduleCoordinator

    @Before
    fun setUp() {
        repository = AlarmRepository.create(InMemoryAlarmStorage())
        harness = AlarmPresentationHarness(repository)
        stopUseCase = AlarmStopUseCase(repository, harness.coordinator)
        coordinator = AlarmScheduleCoordinator(
            repository = repository,
            scheduler = AlarmScheduler(gateway),
            firingStop = stopUseCase,
        )
    }

    private fun alarm(occurrenceId: String = "occ-1"): Alarm = Alarm(
        id = "alarm-1",
        occurrenceId = occurrenceId,
        triggerAt = now.plusSeconds(60),
        timeZone = tokyo,
    )

    private suspend fun fireIt(alarm: Alarm): Alarm {
        repository.save(alarm, now)
        repository.fire(alarm.occurrenceId, alarm.triggerAt, now)
        harness.coordinator.onFired(alarm)
        return alarm
    }

    @Test
    fun disablingWhileFiringStopsNotificationAndVibration() = runBlocking {
        val firing = fireIt(alarm())

        coordinator.save(before = firing, after = firing.copy(enabled = false), now = now.plusSeconds(1))

        assertEquals(AlarmState.STOPPED, repository.occurrence("occ-1")?.state)
        assertEquals(listOf("occ-1"), harness.notifier.cancelled)
        assertNull(harness.vibration.activeTarget)
        assertEquals(1, harness.service.stops)
    }

    @Test
    fun deletingWhileFiringStopsNotificationAndVibration() = runBlocking {
        val firing = fireIt(alarm())

        coordinator.delete(firing, now.plusSeconds(1))

        assertEquals(AlarmState.STOPPED, repository.occurrence("occ-1")?.state)
        assertEquals(listOf("occ-1"), harness.notifier.cancelled)
        assertNull(harness.vibration.activeTarget)
        assertTrue(gateway.scheduled.isEmpty())
    }

    @Test
    fun editingPendingAlarmDoesNotStopAnything() = runBlocking {
        val pending = alarm()
        repository.save(pending, now)

        coordinator.save(before = pending, after = pending.copy(label = "new"), now = now.plusSeconds(1))

        assertTrue(harness.notifier.cancelled.isEmpty())
        assertTrue(harness.service.stops == 0)
    }
}
