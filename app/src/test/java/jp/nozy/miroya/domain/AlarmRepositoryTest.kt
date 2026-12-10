package jp.nozy.miroya.domain

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * 保存・発火・停止・期限切れ・論理削除のリポジトリ契約（AC3 / AC10 / AC16 / AC17）。
 *
 * 本番の Room 実装もこの契約を満たす（同じ実装クラスを SQLite のストレージに差し替えて使う）。
 */
class AlarmRepositoryTest {

    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val now = Instant.parse("2026-12-10T00:00:00Z")
    private val triggerAt = Instant.parse("2026-12-10T03:00:00Z")
    private lateinit var repository: AlarmRepository

    @Before
    fun setUp() {
        repository = AlarmRepository.create(InMemoryAlarmStorage())
    }

    private fun alarm(
        id: String = "alarm-1",
        triggerAt: Instant = Instant.parse("2026-12-10T03:00:00Z"),
        state: AlarmState = AlarmState.PENDING,
        enabled: Boolean = true,
        deletedAt: Instant? = null,
        occurrenceId: String = "occ-1",
    ) = Alarm(
        id = id,
        occurrenceId = occurrenceId,
        triggerAt = triggerAt,
        timeZone = tokyo,
        label = "くすり",
        enabled = enabled,
        updatedAt = now,
        deletedAt = deletedAt,
        state = state,
    )

    @Test
    fun save_newAlarm_appearsInActiveList() = runBlocking {
        val saved = alarm()
        repository.save(saved, now)

        assertEquals(listOf(saved), repository.listActive())
        assertEquals(saved, repository.get("alarm-1"))
    }

    @Test
    fun listActive_ordersByTriggerAtThenRegistrationOrder() = runBlocking {
        val later = alarm(id = "a-later", occurrenceId = "occ-later", triggerAt = Instant.parse("2026-12-10T05:00:00Z"))
        val earlierSecond = alarm(id = "b-earlier2", occurrenceId = "occ-e2", triggerAt = Instant.parse("2026-12-10T03:00:00Z"))
        val earlierFirst = alarm(id = "c-earlier1", occurrenceId = "occ-e1", triggerAt = Instant.parse("2026-12-10T03:00:00Z"))

        repository.save(later, now)
        repository.save(earlierSecond, now)
        repository.save(earlierFirst, now)

        // 同時刻は登録順（保存した順）。保存順は later → earlierSecond → earlierFirst。
        assertEquals(
            listOf("b-earlier2", "c-earlier1", "a-later"),
            repository.listActive().map { it.id },
        )
    }

    @Test
    fun fire_fromPending_transitionsToFiringOnce() = runBlocking {
        // AC3: 未発火から発火中へ一度だけ。
        val saved = alarm()
        repository.save(saved, now)

        assertEquals(FireOutcome.FIRED, repository.fire(saved.occurrenceId, saved.triggerAt, now))
        assertEquals(AlarmState.FIRING, repository.get("alarm-1")!!.state)
        assertEquals(FireOutcome.ALREADY_FIRING, repository.fire(saved.occurrenceId, saved.triggerAt, now))
        assertEquals(AlarmState.FIRING, repository.get("alarm-1")!!.state)
    }

    @Test
    fun fire_whenTriggerAtDoesNotMatch_isStale() = runBlocking {
        // §4.1: 保存済みの発火日時と届いた発火日時が違えば発火しない（古い通知の取り違え防止）。
        val saved = alarm()
        repository.save(saved, now)

        assertEquals(FireOutcome.STALE, repository.fire(saved.occurrenceId, saved.triggerAt.plusSeconds(60), now))
        assertEquals(AlarmState.PENDING, repository.get("alarm-1")!!.state)
        assertEquals(FireOutcome.FIRED, repository.fire(saved.occurrenceId, saved.triggerAt, now))
    }

    @Test
    fun fire_whenOccurrenceIsUnknown_isStale() = runBlocking {
        repository.save(alarm(), now)

        assertEquals(FireOutcome.STALE, repository.fire("occ-unknown", triggerAt, now))
    }

    @Test
    fun fire_whenAlarmIsDisabled_isStale() = runBlocking {
        val disabled = alarm(enabled = false)
        repository.save(disabled, now)

        assertEquals(FireOutcome.STALE, repository.fire(disabled.occurrenceId, disabled.triggerAt, now))
        assertEquals(AlarmState.PENDING, repository.get("alarm-1")!!.state)
    }

    @Test
    fun fire_whenAlarmIsDeleted_isStale() = runBlocking {
        // §4.1: 無効化や削除の直後に古い通知が届いても発火しない。
        val deleted = alarm(deletedAt = now)
        repository.save(deleted, now)

        assertEquals(FireOutcome.STALE, repository.fire(deleted.occurrenceId, deleted.triggerAt, now))
    }

    @Test
    fun fire_afterReschedule_oldOccurrenceBecomesStale() = runBlocking {
        // AC17: 発火日時を変えると occurrence_id が変わり、前の発火通知は無効。
        val before = alarm()
        repository.save(before, now)

        repository.save(
            AlarmRules.rescheduled(
                alarm = before,
                triggerAt = Instant.parse("2026-12-11T03:00:00Z"),
                timeZone = tokyo,
                now = now,
                newOccurrenceId = { "occ-2" },
            ),
            now,
        )

        assertEquals(FireOutcome.STALE, repository.fire("occ-1", triggerAt, now))
        assertEquals(FireOutcome.FIRED, repository.fire("occ-2", Instant.parse("2026-12-11T03:00:00Z"), now))
        assertEquals("occ-2", repository.get("alarm-1")!!.occurrenceId)
    }

    @Test
    fun stop_twice_isIdempotent() = runBlocking {
        // AC3: 重複した停止でも結果は同じ。
        val saved = alarm(state = AlarmState.FIRING)
        repository.save(saved, now)

        assertEquals(StopOutcome.STOPPED, repository.stop(saved.occurrenceId, now))
        assertEquals(AlarmState.STOPPED, repository.get("alarm-1")!!.state)
        assertEquals(StopOutcome.ALREADY_STOPPED, repository.stop(saved.occurrenceId, now))
        assertEquals(AlarmState.STOPPED, repository.get("alarm-1")!!.state)
    }

    @Test
    fun stop_whenStillPending_stopsWithoutFiring() = runBlocking {
        val saved = alarm()
        repository.save(saved, now)

        assertEquals(StopOutcome.STOPPED, repository.stop(saved.occurrenceId, now))
        assertEquals(FireOutcome.STALE, repository.fire(saved.occurrenceId, saved.triggerAt, now))
    }

    @Test
    fun expire_marksExpiredAndBlocksLaterFire() = runBlocking {
        // AC4: 発火せずに期限を過ぎた項目は期限切れ（遅れて発火させない）。
        val saved = alarm()
        repository.save(saved, now)

        assertTrue(repository.expire(saved.occurrenceId, now.plusSeconds(60)))
        assertEquals(AlarmState.EXPIRED, repository.get("alarm-1")!!.state)
        assertEquals(FireOutcome.STALE, repository.fire(saved.occurrenceId, saved.triggerAt, now.plusSeconds(120)))
    }

    @Test
    fun rescheduleExpiredOccurrence_createsFreshOccurrence() = runBlocking {
        // AC10: 期限切れ・停止済みの再利用は明示的な再予約で新しい occurrence_id を作る。
        val saved = alarm(state = AlarmState.EXPIRED)
        repository.save(saved, now)

        val rescheduled = AlarmRules.rescheduled(
            alarm = repository.get("alarm-1")!!,
            triggerAt = Instant.parse("2026-12-11T03:00:00Z"),
            timeZone = tokyo,
            now = now,
            newOccurrenceId = { "occ-reserved" },
        )
        repository.save(rescheduled, now)

        assertEquals("occ-reserved", rescheduled.occurrenceId)
        assertEquals(AlarmState.PENDING, repository.get("alarm-1")!!.state)
        assertEquals(FireOutcome.STALE, repository.fire("occ-1", triggerAt, now))
        assertEquals(FireOutcome.FIRED, repository.fire("occ-reserved", Instant.parse("2026-12-11T03:00:00Z"), now))
    }

    @Test
    fun logicalDelete_removesFromActiveListAndKeepsRow() = runBlocking {
        // AC16: 一覧から消え、行は deleted_at 付きで残る。
        val saved = alarm()
        repository.save(saved, now)

        repository.logicalDelete("alarm-1", now)

        assertTrue(repository.listActive().isEmpty())
        val row = repository.get("alarm-1")!!
        assertEquals(now, row.deletedAt)
        assertEquals(saved.occurrenceId, row.occurrenceId)
    }

    @Test
    fun logicalDelete_isIdempotentAndKeepsFirstDeletionTime() = runBlocking {
        repository.save(alarm(), now)

        repository.logicalDelete("alarm-1", now)
        repository.logicalDelete("alarm-1", now.plusSeconds(600))

        assertEquals(now, repository.get("alarm-1")!!.deletedAt)
    }

    @Test
    fun disableThenEnableBeforeTrigger_keepsSameTriggerAndOccurrence() = runBlocking {
        // AC10: 発火前の無効化で発火せず、元の日時より前の再有効化で同じ日時に発火する。
        val saved = alarm()
        repository.save(saved, now)

        repository.save(AlarmRules.disabled(saved, now), now)
        assertEquals(FireOutcome.STALE, repository.fire(saved.occurrenceId, saved.triggerAt, now))

        val reenabled = AlarmRules.enableAgain(repository.get("alarm-1")!!, now.plusSeconds(30), { "unused" })
        assertTrue(reenabled is EnableAgainResult.Enabled)
        val after = (reenabled as EnableAgainResult.Enabled).alarm
        repository.save(after, now.plusSeconds(30))

        assertEquals(saved.occurrenceId, repository.get("alarm-1")!!.occurrenceId)
        assertEquals(saved.triggerAt, repository.get("alarm-1")!!.triggerAt)
        assertEquals(FireOutcome.FIRED, repository.fire(saved.occurrenceId, saved.triggerAt, now.plusSeconds(60)))
    }

    @Test
    fun save_keepsOccurrenceRowOfPreviousReservation() = runBlocking {
        // 旧 occurrence_id の行は残し、状態で無効を判定できる（§4.1）。
        val saved = alarm(state = AlarmState.FIRING)
        repository.save(saved, now)

        val rescheduled = AlarmRules.rescheduled(
            alarm = repository.get("alarm-1")!!,
            triggerAt = Instant.parse("2026-12-11T03:00:00Z"),
            timeZone = tokyo,
            now = now,
            newOccurrenceId = { "occ-2" },
        )
        repository.save(rescheduled, now)

        val oldOccurrence = repository.occurrence("occ-1")
        assertEquals(AlarmState.FIRING, oldOccurrence!!.state)
        assertEquals("alarm-1", oldOccurrence.alarmId)
        assertNotEquals(rescheduled.occurrenceId, oldOccurrence.occurrenceId)
        assertNull(repository.occurrence("occ-does-not-exist"))
    }
}
