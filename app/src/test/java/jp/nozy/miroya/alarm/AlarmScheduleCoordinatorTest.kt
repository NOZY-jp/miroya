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
 * 保存・編集・削除のときに OS の予約を追従させる（AC10 / AC17）。
 */
class AlarmScheduleCoordinatorTest {

    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val now = Instant.parse("2026-12-10T00:00:00Z")
    private val gateway = FakeAlarmClockGateway()
    private val scheduler = AlarmScheduler(gateway)
    private lateinit var repository: AlarmRepository
    private lateinit var coordinator: AlarmScheduleCoordinator

    @Before
    fun setUp() {
        repository = AlarmRepository.create(InMemoryAlarmStorage())
        coordinator = AlarmScheduleCoordinator(repository, scheduler)
    }

    private fun alarm(
        occurrenceId: String = "occ-1",
        triggerAt: Instant = Instant.parse("2026-12-10T03:00:00Z"),
        state: AlarmState = AlarmState.PENDING,
    ) = Alarm(
        id = "alarm-1",
        occurrenceId = occurrenceId,
        triggerAt = triggerAt,
        timeZone = tokyo,
        updatedAt = now,
        state = state,
    )

    @Test
    fun saveNew_schedulesAndStores() = runBlocking {
        val result = coordinator.save(before = null, after = alarm(), now = now)

        assertTrue(result is ScheduleResult.Scheduled)
        assertEquals(1, gateway.scheduled.size)
        assertEquals("occ-1", repository.listActive().single().occurrenceId)
    }

    @Test
    fun reschedule_cancelsOldOccurrenceAndSchedulesNew() = runBlocking {
        // AC17: 発火日時を変えたら旧 occurrence_id の予約を取り消す。
        val before = alarm()
        coordinator.save(before = null, after = before, now = now)

        val after = AlarmRules.rescheduled(
            alarm = before,
            triggerAt = Instant.parse("2026-12-11T03:00:00Z"),
            timeZone = tokyo,
            now = now,
            newOccurrenceId = { "occ-2" },
        )
        coordinator.save(before = before, after = after, now = now)

        assertEquals("occ-1", gateway.cancelled.single().occurrenceId)
        assertEquals(setOf("occ-2"), gateway.scheduled.keys)
        assertEquals(Instant.parse("2026-12-11T03:00:00Z"), gateway.scheduled.getValue("occ-2").triggerAt)
    }

    @Test
    fun labelOnlyEdit_keepsSingleRegistration() = runBlocking {
        // AC17: ラベル・振動のみの変更では occurrence_id が変わらないので取消は不要。
        val before = alarm()
        coordinator.save(before = null, after = before, now = now)

        val after = AlarmRules.withDetails(
            alarm = before,
            label = "あたらしい",
            vibrateNotification = false,
            vibrateOverlay = true,
            now = now.plusSeconds(30),
        )
        coordinator.save(before = before, after = after, now = now.plusSeconds(30))

        assertTrue(gateway.cancelled.isEmpty())
        assertEquals(setOf("occ-1"), gateway.scheduled.keys)
    }

    @Test
    fun disable_cancelsOsAlarmAndKeepsOccurrence() = runBlocking {
        // AC10: 発火前の無効化で発火しない。
        val before = alarm()
        coordinator.save(before = null, after = before, now = now)

        val after = AlarmRules.disabled(before, now.plusSeconds(10))
        coordinator.save(before = before, after = after, now = now.plusSeconds(10))

        assertTrue(gateway.scheduled.isEmpty())
        assertEquals("occ-1", gateway.cancelled.single().occurrenceId)
        assertEquals(false, repository.get("alarm-1")!!.enabled)
    }

    @Test
    fun enableAgain_afterTriggerPassed_isNotRegistered() = runBlocking {
        // AC10: 日時が過ぎた予約は登録し直さず、編集画面での再予約に委ねる。
        val past = alarm(triggerAt = Instant.parse("2026-12-09T03:00:00Z"))
        repository.save(past.copy(enabled = false), now)

        val result = coordinator.save(before = past, after = past.copy(enabled = true), now = now)

        assertEquals(ScheduleResult.Skipped, result)
        assertTrue(gateway.scheduled.isEmpty())
    }

    @Test
    fun delete_cancelsOsAlarmAndMarksDeleted() = runBlocking {
        // AC16 / §4: 削除で OS の予約を取り消す。
        val target = alarm()
        coordinator.save(before = null, after = target, now = now)

        coordinator.delete(target, now)

        assertTrue(gateway.scheduled.isEmpty())
        assertEquals("occ-1", gateway.cancelled.single().occurrenceId)
        assertTrue(repository.listActive().isEmpty())
        assertEquals(now, repository.get("alarm-1")!!.deletedAt)
    }
}
