package jp.nozy.miroya.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * 編集・有効化・削除のルール（仕様 v0.1 §4、AC10 / AC16 / AC17）を固定する。
 */
class AlarmRulesTest {

    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val now = Instant.parse("2026-12-10T00:00:00Z")
    private val occurrenceIds = mutableListOf("occ-new-1", "occ-new-2")
    private val nextOccurrenceId: () -> String = { occurrenceIds.removeAt(0) }

    private fun alarm(
        triggerAt: Instant = Instant.parse("2026-12-10T03:00:00Z"),
        state: AlarmState = AlarmState.PENDING,
        enabled: Boolean = true,
        deletedAt: Instant? = null,
    ) = Alarm(
        id = "alarm-1",
        occurrenceId = "occ-1",
        triggerAt = triggerAt,
        timeZone = tokyo,
        label = "くすり",
        enabled = enabled,
        vibrateNotification = true,
        vibrateOverlay = true,
        updatedAt = Instant.parse("2026-12-09T00:00:00Z"),
        deletedAt = deletedAt,
        state = state,
    )

    @Test
    fun newAlarm_defaultsMatchSpec() {
        val alarm = Alarm.create(
            triggerAt = Instant.parse("2026-12-10T03:00:00Z"),
            timeZone = tokyo,
            label = " くすり ",
            now = now,
            newOccurrenceId = nextOccurrenceId,
        )

        assertEquals("local", alarm.origin)
        assertEquals("くすり", alarm.label)
        assertTrue(alarm.enabled)
        assertTrue(alarm.vibrateNotification)
        assertTrue(alarm.vibrateOverlay)
        assertEquals(AlarmState.PENDING, alarm.state)
        assertEquals(now, alarm.updatedAt)
        assertNull(alarm.deletedAt)
        assertTrue(alarm.id.isNotBlank())
        assertTrue(alarm.occurrenceId.isNotBlank())
        assertNotEquals(alarm.id, alarm.occurrenceId)
    }

    @Test
    fun newAlarm_rejectsLabelLongerThan20CharactersByTruncating() {
        val longLabel = "あいうえおかきくけこさしすせそたちつてとなにぬ"

        val alarm = Alarm.create(
            triggerAt = Instant.parse("2026-12-10T03:00:00Z"),
            timeZone = tokyo,
            label = longLabel,
            now = now,
            newOccurrenceId = nextOccurrenceId,
        )

        assertEquals(Alarm.MAX_LABEL_LENGTH, alarm.label.length)
        assertEquals(longLabel.take(Alarm.MAX_LABEL_LENGTH), alarm.label)
    }

    @Test
    fun withDetails_keepsIdOccurrenceAndTriggerAndBumpsUpdatedAt() {
        // AC17: ラベル・振動のみの変更。
        val before = alarm()

        val after = AlarmRules.withDetails(
            alarm = before,
            label = " 新しいラベル ",
            vibrateNotification = false,
            vibrateOverlay = true,
            now = now.plusSeconds(60),
        )

        assertEquals(before.id, after.id)
        assertEquals(before.occurrenceId, after.occurrenceId)
        assertEquals(before.triggerAt, after.triggerAt)
        assertEquals(before.timeZone, after.timeZone)
        assertEquals("新しいラベル", after.label)
        assertEquals(false, after.vibrateNotification)
        assertEquals(true, after.vibrateOverlay)
        assertEquals(now.plusSeconds(60), after.updatedAt)
        assertEquals(AlarmState.PENDING, after.state)
    }

    @Test
    fun rescheduled_issuesNewOccurrenceIdAndKeepsId() {
        // AC17: 発火日時の変更・明示的な再予約。
        val before = alarm()

        val after = AlarmRules.rescheduled(
            alarm = before,
            triggerAt = Instant.parse("2026-12-12T03:00:00Z"),
            timeZone = tokyo,
            now = now,
            newOccurrenceId = nextOccurrenceId,
        )

        assertEquals(before.id, after.id)
        assertNotEquals(before.occurrenceId, after.occurrenceId)
        assertEquals("occ-new-1", after.occurrenceId)
        assertEquals(Instant.parse("2026-12-12T03:00:00Z"), after.triggerAt)
        assertEquals(now, after.updatedAt)
        // 再予約した1回分は未発火から始まる。
        assertEquals(AlarmState.PENDING, after.state)
        assertEquals(true, after.enabled)
    }

    @Test
    fun rescheduled_alsoAppliesLabelAndVibrationInTheSameSave() {
        val before = alarm()

        val after = AlarmRules.rescheduled(
            alarm = before,
            triggerAt = Instant.parse("2026-12-12T03:00:00Z"),
            timeZone = tokyo,
            label = "よやく",
            vibrateNotification = false,
            vibrateOverlay = false,
            now = now,
            newOccurrenceId = nextOccurrenceId,
        )

        assertEquals("よやく", after.label)
        assertEquals(false, after.vibrateNotification)
        assertEquals(false, after.vibrateOverlay)
    }

    @Test
    fun disabled_keepsTriggerAndOccurrence() {
        val before = alarm()

        val after = AlarmRules.disabled(before, now)

        assertEquals(false, after.enabled)
        assertEquals(before.triggerAt, after.triggerAt)
        assertEquals(before.occurrenceId, after.occurrenceId)
        assertEquals(now, after.updatedAt)
    }

    @Test
    fun enableAgain_beforeTrigger_keepsSameTriggerAndOccurrence() {
        // AC10: 元の日時より前に再度有効にすると同じ日時に発火する。
        val before = AlarmRules.disabled(alarm(), now)

        val result = AlarmRules.enableAgain(before, now.plusSeconds(30), nextOccurrenceId)

        assertTrue(result is EnableAgainResult.Enabled)
        val after = (result as EnableAgainResult.Enabled).alarm
        assertEquals(true, after.enabled)
        assertEquals(before.triggerAt, after.triggerAt)
        assertEquals(before.occurrenceId, after.occurrenceId)
        assertEquals(now.plusSeconds(30), after.updatedAt)
    }

    @Test
    fun enableAgain_afterTriggerPassed_requiresExplicitReschedule() {
        // AC10: 日時が過ぎていれば編集から明示的に再予約する。
        val before = AlarmRules.disabled(alarm(triggerAt = Instant.parse("2026-12-10T03:00:00Z")), now)

        val result = AlarmRules.enableAgain(
            alarm = before,
            now = Instant.parse("2026-12-10T04:00:00Z"),
            newOccurrenceId = nextOccurrenceId,
        )

        assertEquals(EnableAgainResult.NeedsReschedule, result)
    }

    @Test
    fun enableAgain_whenStoppedOrExpired_requiresExplicitReschedule() {
        listOf(AlarmState.STOPPED, AlarmState.EXPIRED).forEach { state ->
            val result = AlarmRules.enableAgain(alarm(state = state), now, nextOccurrenceId)
            assertEquals("state=$state", EnableAgainResult.NeedsReschedule, result)
        }
    }

    @Test
    fun enableAgain_whenDeleted_staysStale() {
        val deleted = AlarmRules.deleted(alarm(), now)

        val result = AlarmRules.enableAgain(deleted, now, nextOccurrenceId)

        assertEquals(EnableAgainResult.Deleted, result)
    }

    @Test
    fun deleted_recordsTombstoneAndKeepsIdAndOccurrence() {
        // AC16: 行は残し、deleted_at を記録する。
        val before = alarm()

        val after = AlarmRules.deleted(before, now)

        assertEquals(now, after.deletedAt)
        assertEquals(before.id, after.id)
        assertEquals(before.occurrenceId, after.occurrenceId)
        assertEquals(before.triggerAt, after.triggerAt)
        assertEquals(now, after.updatedAt)
    }

    @Test
    fun isActive_requiresEnabledNotDeletedPendingAndFutureTrigger() {
        assertTrue(alarm(triggerAt = now.plusSeconds(60)).isActive(now))
        assertEquals(false, alarm(triggerAt = now.plusSeconds(60), enabled = false).isActive(now))
        assertEquals(false, alarm(triggerAt = now.minusSeconds(60)).isActive(now))
        assertEquals(false, alarm(state = AlarmState.STOPPED).isActive(now))
    }
}
