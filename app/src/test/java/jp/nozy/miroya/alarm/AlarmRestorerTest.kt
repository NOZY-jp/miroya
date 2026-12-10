package jp.nozy.miroya.alarm

import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRepository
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
 * 再起動・権限回復時の復元（AC3 / AC4 / AC6）。
 */
class AlarmRestorerTest {

    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val now = Instant.parse("2026-12-10T00:00:00Z")
    private val gateway = FakeAlarmClockGateway()
    private val scheduler = AlarmScheduler(gateway)
    private lateinit var repository: AlarmRepository
    private lateinit var restorer: AlarmRestorer

    @Before
    fun setUp() {
        repository = AlarmRepository.create(InMemoryAlarmStorage())
        restorer = AlarmRestorer(repository, scheduler)
    }

    private fun alarm(
        id: String,
        occurrenceId: String = "occ-$id",
        triggerAt: Instant = Instant.parse("2026-12-10T03:00:00Z"),
        state: AlarmState = AlarmState.PENDING,
        enabled: Boolean = true,
    ) = Alarm(
        id = id,
        occurrenceId = occurrenceId,
        triggerAt = triggerAt,
        timeZone = tokyo,
        enabled = enabled,
        updatedAt = now,
        state = state,
    )

    @Test
    fun restore_futurePendingIsRegisteredOnce() = runBlocking {
        repository.save(alarm("a"), now)
        repository.save(alarm("b", triggerAt = Instant.parse("2026-12-11T03:00:00Z")), now)

        val report = restorer.restore(now)

        assertEquals(2, report.scheduled)
        assertEquals(setOf("occ-a", "occ-b"), gateway.scheduled.keys)
    }

    @Test
    fun restore_pastPendingBecomesExpiredAndIsNotScheduled() = runBlocking {
        // AC4: 発火せずに期限を過ぎた項目は期限切れにし、遅れて発火させない。
        repository.save(alarm("a", triggerAt = now.minusSeconds(60)), now)

        val report = restorer.restore(now)

        assertEquals(1, report.expired)
        assertEquals(0, report.scheduled)
        assertTrue(gateway.scheduled.isEmpty())
        assertEquals(AlarmState.EXPIRED, repository.get("a")!!.state)
    }

    @Test
    fun restore_firingIsNotFiredAgain() = runBlocking {
        // AC3 / AC4: 発火中に再起動した項目は再発火させない。
        repository.save(alarm("a", state = AlarmState.FIRING), now)

        val report = restorer.restore(now)

        assertEquals(0, report.scheduled)
        assertTrue(gateway.scheduled.isEmpty())
        assertEquals(AlarmState.FIRING, repository.get("a")!!.state)
    }

    @Test
    fun restore_stoppedAndExpiredAreLeftAlone() = runBlocking {
        repository.save(alarm("a", state = AlarmState.STOPPED), now)
        repository.save(alarm("b", state = AlarmState.EXPIRED), now)

        val report = restorer.restore(now)

        assertEquals(0, report.scheduled)
        assertEquals(0, report.expired)
        assertTrue(gateway.scheduled.isEmpty())
        assertEquals(AlarmState.STOPPED, repository.get("a")!!.state)
        assertEquals(AlarmState.EXPIRED, repository.get("b")!!.state)
    }

    @Test
    fun restore_disabledIsNotRegistered() = runBlocking {
        repository.save(alarm("a", enabled = false), now)

        val report = restorer.restore(now)

        assertEquals(0, report.scheduled)
        assertTrue(gateway.scheduled.isEmpty())
        assertEquals(AlarmState.PENDING, repository.get("a")!!.state)
    }

    @Test
    fun restore_withoutExactAlarmPermission_reportsBlockedAndKeepsPending() = runBlocking {
        // AC6: 許可が戻ったら将来の有効な予約を復元する。未許可のあいだは「予約できていない」ままにする。
        gateway.exactAlarmAllowed = false
        repository.save(alarm("a"), now)

        val report = restorer.restore(now)

        assertEquals(0, report.scheduled)
        assertEquals(1, report.blockedByPermission)
        assertEquals(AlarmState.PENDING, repository.get("a")!!.state)
        assertTrue(gateway.scheduled.isEmpty())
    }

    @Test
    fun restore_afterPermissionGrantedRegistersThePendingReservation() = runBlocking {
        gateway.exactAlarmAllowed = false
        repository.save(alarm("a"), now)
        restorer.restore(now)

        gateway.exactAlarmAllowed = true
        val report = restorer.restore(now)

        assertEquals(1, report.scheduled)
        assertEquals(setOf("occ-a"), gateway.scheduled.keys)
    }

    @Test
    fun restore_twiceDoesNotDuplicateRegistrations() = runBlocking {
        repository.save(alarm("a"), now)

        restorer.restore(now)
        restorer.restore(now)

        // 同じ occurrence_id は同じ PendingIntent なので置き換わる（重複しない）。
        assertEquals(1, gateway.scheduled.size)
        assertEquals(setOf("occ-a"), gateway.scheduled.keys)
    }

    @Test
    fun restore_skipsDeletedAlarms() = runBlocking {
        repository.save(alarm("a"), now)
        repository.logicalDelete("a", now)

        val report = restorer.restore(now)

        assertEquals(0, report.scheduled)
        assertTrue(gateway.scheduled.isEmpty())
    }
}
