package jp.nozy.miroya.alarm

import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.domain.AlarmState
import jp.nozy.miroya.domain.InMemoryAlarmStorage
import jp.nozy.miroya.domain.StopOutcome
import jp.nozy.miroya.service.AlarmPresentationHarness
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * 停止の入り口（§2・§3、AC3 / AC11）。
 *
 * どの経路から止めても同じ処理を通り、その 1 件の通知と表示を消して振動を止める。
 */
class AlarmStopUseCaseTest {

    private val zone = ZoneId.of("Asia/Tokyo")
    private val now = Instant.parse("2026-12-10T00:00:00Z")
    private lateinit var repository: AlarmRepository
    private lateinit var harness: AlarmPresentationHarness
    private lateinit var stopUseCase: AlarmStopUseCase

    @Before
    fun setUp() {
        repository = AlarmRepository.create(InMemoryAlarmStorage())
        harness = AlarmPresentationHarness(repository)
        stopUseCase = AlarmStopUseCase(repository, harness.coordinator)
    }

    private suspend fun fireOccurrence(id: String, offsetSeconds: Long = 0): Alarm {
        val alarm = Alarm(
            id = "alarm-$id",
            occurrenceId = "occ-$id",
            triggerAt = now.plusSeconds(offsetSeconds),
            timeZone = zone,
        )
        repository.save(alarm, now)
        repository.fire(alarm.occurrenceId, alarm.triggerAt, now)
        harness.coordinator.onFired(alarm)
        return alarm
    }

    @Test
    fun stopMarksStoppedAndEndsNotificationAndVibration() = runBlocking {
        fireOccurrence("a")

        val outcome = stopUseCase.stop("occ-a", now.plusSeconds(1))

        assertEquals(StopOutcome.STOPPED, outcome)
        assertEquals(AlarmState.STOPPED, repository.occurrence("occ-a")?.state)
        assertEquals(listOf("occ-a"), harness.notifier.cancelled)
        assertNull(harness.vibration.activeTarget)
        assertEquals(1, harness.service.stops)
    }

    @Test
    fun stopTwiceIsIdempotent() = runBlocking {
        fireOccurrence("a")

        stopUseCase.stop("occ-a", now.plusSeconds(1))
        val second = stopUseCase.stop("occ-a", now.plusSeconds(2))

        assertEquals(StopOutcome.ALREADY_STOPPED, second)
        assertEquals(1, harness.service.stops)
        assertEquals(1, harness.engine.pulses.size)
    }

    @Test
    fun stopOnlyAffectsTheTargetedOccurrence() = runBlocking {
        // AC11: 通知 A の停止は対応する 1 件だけを終了し、他へ影響しない。
        fireOccurrence("a")
        fireOccurrence("b", offsetSeconds = 1)

        stopUseCase.stop("occ-a", now.plusSeconds(1))

        assertEquals(AlarmState.STOPPED, repository.occurrence("occ-a")?.state)
        assertEquals(AlarmState.FIRING, repository.occurrence("occ-b")?.state)
        assertEquals("occ-b", harness.vibration.activeTarget?.occurrenceId)
        assertEquals(0, harness.service.stops)
    }

    @Test
    fun stopOfUnknownOccurrenceChangesNothing() = runBlocking {
        val outcome = stopUseCase.stop("occ-missing", now)

        assertEquals(StopOutcome.IGNORED, outcome)
        assertTrue(harness.notifier.cancelled.isEmpty() || harness.notifier.cancelled == listOf("occ-missing"))
        assertNull(harness.coordinator.active)
    }

    @Test
    fun stopIfFiringStopsOnlyFiringOccurrences() = runBlocking {
        // 発火中の無効化・削除も同じ停止処理を通す（§3）。
        fireOccurrence("a")
        repository.save(
            Alarm(
                id = "alarm-pending",
                occurrenceId = "occ-pending",
                triggerAt = now.plusSeconds(600),
                timeZone = zone,
            ),
            now,
        )

        assertTrue(stopUseCase.stopIfFiring("occ-a", now.plusSeconds(1)))
        assertFalse(stopUseCase.stopIfFiring("occ-pending", now.plusSeconds(1)))
        assertEquals(AlarmState.STOPPED, repository.occurrence("occ-a")?.state)
        assertEquals(AlarmState.PENDING, repository.occurrence("occ-pending")?.state)
    }
}
