package jp.nozy.miroya.alarm

import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.domain.AlarmRules
import jp.nozy.miroya.domain.AlarmState
import jp.nozy.miroya.domain.InMemoryAlarmStorage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * 発火レシーバーの照合（AC3 / AC10 / AC17）。
 *
 * Intent から受け取った `alarm_id` / `occurrence_id` / `trigger_at` と DB の最新状態が一致したときだけ
 * 発火し、発火コーディネーター（#5 で通知 A/B・振動を接続）へ 1 度だけ引き渡す。
 */
class AlarmFireUseCaseTest {

    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val now = Instant.parse("2026-12-10T03:00:00Z")
    private val triggerAt = Instant.parse("2026-12-10T03:00:00Z")

    private lateinit var repository: AlarmRepository
    private lateinit var coordinator: RecordingCoordinator
    private lateinit var useCase: AlarmFireUseCase

    @Before
    fun setUp() {
        repository = AlarmRepository.create(InMemoryAlarmStorage())
        coordinator = RecordingCoordinator()
        useCase = AlarmFireUseCase(repository, coordinator)
    }

    private fun alarm(
        occurrenceId: String = "occ-1",
        triggerAt: Instant = this.triggerAt,
        state: AlarmState = AlarmState.PENDING,
        enabled: Boolean = true,
        deletedAt: Instant? = null,
    ) = Alarm(
        id = "alarm-1",
        occurrenceId = occurrenceId,
        triggerAt = triggerAt,
        timeZone = tokyo,
        enabled = enabled,
        deletedAt = deletedAt,
        updatedAt = now,
        state = state,
    )

    @Test
    fun matchingRecordFiresOnceAndNotifiesCoordinator() = runBlocking {
        repository.save(alarm(), now)

        val result = useCase.onAlarmFired("alarm-1", "occ-1", triggerAt, now)

        assertTrue("Fired を期待したが $result", result is FireHandling.Fired)
        assertEquals(AlarmState.FIRING, repository.get("alarm-1")!!.state)
        assertEquals(listOf("occ-1"), coordinator.fired.map { it.occurrenceId })
    }

    @Test
    fun duplicateCallbackDoesNotNotifyCoordinatorAgain() = runBlocking {
        // AC3: 古い発火通知・重複した発火で二重に表示しない。
        repository.save(alarm(), now)
        useCase.onAlarmFired("alarm-1", "occ-1", triggerAt, now)

        val second = useCase.onAlarmFired("alarm-1", "occ-1", triggerAt, now.plusSeconds(1))

        assertTrue("Ignored を期待したが $second", second is FireHandling.Ignored)
        assertEquals(1, coordinator.fired.size)
    }

    @Test
    fun triggerAtMismatchIsIgnored() = runBlocking {
        // §4.1: 保存済みの発火日時と届いた発火日時が違えば発火しない。
        repository.save(alarm(), now)

        val result = useCase.onAlarmFired("alarm-1", "occ-1", triggerAt.plusSeconds(60), now)

        assertTrue("Ignored を期待したが $result", result is FireHandling.Ignored)
        assertEquals(AlarmState.PENDING, repository.get("alarm-1")!!.state)
        assertTrue(coordinator.fired.isEmpty())
    }

    @Test
    fun alarmIdMismatchIsIgnored() = runBlocking {
        repository.save(alarm(), now)

        val result = useCase.onAlarmFired("other-alarm", "occ-1", triggerAt, now)

        assertTrue("Ignored を期待したが $result", result is FireHandling.Ignored)
        assertEquals(AlarmState.PENDING, repository.get("alarm-1")!!.state)
        assertTrue(coordinator.fired.isEmpty())
    }

    @Test
    fun disabledAlarmIsIgnored() = runBlocking {
        // AC10: 発火前の無効化で発火しない。
        repository.save(alarm(enabled = false), now)

        val result = useCase.onAlarmFired("alarm-1", "occ-1", triggerAt, now)

        assertTrue("Ignored を期待したが $result", result is FireHandling.Ignored)
        assertEquals(AlarmState.PENDING, repository.get("alarm-1")!!.state)
        assertTrue(coordinator.fired.isEmpty())
    }

    @Test
    fun deletedAlarmIsIgnored() = runBlocking {
        repository.save(alarm(deletedAt = now), now)

        val result = useCase.onAlarmFired("alarm-1", "occ-1", triggerAt, now)

        assertTrue("Ignored を期待したが $result", result is FireHandling.Ignored)
        assertTrue(coordinator.fired.isEmpty())
    }

    @Test
    fun oldOccurrenceAfterRescheduleIsIgnored() = runBlocking {
        // AC17: 再予約で occurrence_id が変わると、前の発火通知は無効。
        val first = alarm()
        repository.save(first, now)
        repository.save(
            AlarmRules.rescheduled(
                alarm = first,
                triggerAt = triggerAt.plusSeconds(3600),
                timeZone = tokyo,
                now = now,
                newOccurrenceId = { "occ-2" },
            ),
            now,
        )

        val oldResult = useCase.onAlarmFired("alarm-1", "occ-1", triggerAt, now)
        val newResult = useCase.onAlarmFired("alarm-1", "occ-2", triggerAt.plusSeconds(3600), now)

        assertTrue("Ignored を期待したが $oldResult", oldResult is FireHandling.Ignored)
        assertTrue("Fired を期待したが $newResult", newResult is FireHandling.Fired)
        assertEquals(listOf("occ-2"), coordinator.fired.map { it.occurrenceId })
    }

    @Test
    fun stoppedOccurrenceIsIgnored() = runBlocking {
        repository.save(alarm(), now)
        repository.stop("occ-1", now)

        val result = useCase.onAlarmFired("alarm-1", "occ-1", triggerAt, now)

        assertTrue("Ignored を期待したが $result", result is FireHandling.Ignored)
        assertTrue(coordinator.fired.isEmpty())
    }

    @Test
    fun unknownOccurrenceIsIgnored() = runBlocking {
        repository.save(alarm(), now)

        val result = useCase.onAlarmFired("alarm-1", "occ-unknown", triggerAt, now)

        assertTrue("Ignored を期待したが $result", result is FireHandling.Ignored)
        assertTrue(coordinator.fired.isEmpty())
    }

    private class RecordingCoordinator : AlarmFireCoordinator {
        val fired = mutableListOf<Alarm>()

        override suspend fun onFired(alarm: Alarm) {
            fired += alarm
        }
    }
}
