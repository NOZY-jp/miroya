package jp.nozy.miroya.alarm

import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * AlarmManager への正確な予約の登録・取消（AC1 / AC6 / AC7）。
 */
class AlarmSchedulerTest {

    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val now = Instant.parse("2026-12-10T00:00:00Z")
    private val gateway = FakeAlarmClockGateway()
    private val scheduler = AlarmScheduler(gateway)

    private fun alarm(
        id: String = "alarm-1",
        occurrenceId: String = "occ-1",
        triggerAt: Instant = Instant.parse("2026-12-10T03:00:00Z"),
        state: AlarmState = AlarmState.PENDING,
        enabled: Boolean = true,
        deletedAt: Instant? = null,
        label: String = "くすり",
    ) = Alarm(
        id = id,
        occurrenceId = occurrenceId,
        triggerAt = triggerAt,
        timeZone = tokyo,
        label = label,
        enabled = enabled,
        deletedAt = deletedAt,
        updatedAt = now,
        state = state,
    )

    @Test
    fun schedule_enabledPendingFuture_registersExactAlarm() {
        val result = scheduler.schedule(alarm(), now)

        assertTrue("Scheduled を期待したが $result", result is ScheduleResult.Scheduled)
        assertEquals(1, gateway.scheduled.size)
        val request = gateway.scheduled.getValue("occ-1")
        assertEquals("alarm-1", request.alarmId)
        assertEquals(Instant.parse("2026-12-10T03:00:00Z"), request.triggerAt)
        assertEquals("くすり", request.label)
    }

    @Test
    fun schedule_whenExactAlarmNotAllowed_reportsWithoutRegistering() {
        // AC6: 正確な予約が未許可でも保存はでき、「予約できていません」として扱える。
        gateway.exactAlarmAllowed = false

        val result = scheduler.schedule(alarm(), now)

        assertTrue("ExactAlarmNotAllowed を期待したが $result", result is ScheduleResult.ExactAlarmNotAllowed)
        assertTrue(gateway.scheduled.isEmpty())
    }

    @Test
    fun schedule_disabledAlarm_cancelsExistingAndSkips() {
        gateway.setAlarmClock(AlarmRequest("alarm-1", "occ-1", Instant.parse("2026-12-10T03:00:00Z"), ""))

        val result = scheduler.schedule(alarm(enabled = false), now)

        assertEquals(ScheduleResult.Skipped, result)
        assertTrue(gateway.scheduled.isEmpty())
        assertEquals("occ-1", gateway.cancelled.single().occurrenceId)
    }

    @Test
    fun schedule_deletedAlarm_skips() {
        val result = scheduler.schedule(alarm(deletedAt = now), now)

        assertEquals(ScheduleResult.Skipped, result)
        assertTrue(gateway.scheduled.isEmpty())
    }

    @Test
    fun schedule_alreadyFiringOrStopped_skips() {
        listOf(AlarmState.FIRING, AlarmState.STOPPED, AlarmState.EXPIRED).forEach { state ->
            gateway.scheduled.clear()
            val result = scheduler.schedule(alarm(state = state), now)
            assertEquals("state=$state", ScheduleResult.Skipped, result)
            assertTrue("state=$state", gateway.scheduled.isEmpty())
        }
    }

    @Test
    fun schedule_pastTrigger_skips() {
        val result = scheduler.schedule(alarm(triggerAt = now.minusSeconds(1)), now)

        assertEquals(ScheduleResult.Skipped, result)
        assertTrue(gateway.scheduled.isEmpty())
    }

    @Test
    fun cancel_usesSameOccurrenceIdentityAsRegistration() {
        val target = alarm()
        scheduler.schedule(target, now)

        scheduler.cancel(target)

        assertTrue(gateway.scheduled.isEmpty())
        assertEquals(target.occurrenceId, gateway.cancelled.single().occurrenceId)
        assertEquals(target.triggerAt, gateway.cancelled.single().triggerAt)
    }
}
