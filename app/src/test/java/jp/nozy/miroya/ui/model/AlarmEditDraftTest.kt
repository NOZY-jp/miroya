package jp.nozy.miroya.ui.model

import jp.nozy.miroya.domain.Alarm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * S2 の入力状態（仕様 §1・§4、AC12 / AC17）。
 *
 * 時計盤と数字入力のどちらで選んでも同じ時刻を持ち、保存前に発火日時を確定できる。
 */
class AlarmEditDraftTest {

    private val zone = ZoneId.of("Asia/Tokyo")

    /** 2026-12-10 09:00 JST。 */
    private val now = Instant.parse("2026-12-10T00:00:00Z")

    private fun alarm(id: String, triggerAt: Instant) = Alarm(
        id = "alarm-$id",
        occurrenceId = "occ-$id",
        triggerAt = triggerAt,
        timeZone = zone,
    )

    @Test
    fun startsOneHourLaterForANewAlarm() {
        val draft = AlarmEditDraft.new(now, zone)

        assertEquals(LocalTime.of(10, 0), draft.time)
        assertEquals(TimeInputMode.DIAL, draft.inputMode)
    }

    @Test
    fun startsFromTheSavedTimeWhenEditing() {
        val draft = AlarmEditDraft.from(alarm("a", Instant.parse("2026-12-11T03:34:00Z")), zone)

        assertEquals(LocalTime.of(12, 34), draft.time)
        assertFalse(draft.timeChanged())
    }

    @Test
    fun keepsTheTimeWhenSwitchingInputMode() {
        // 仕様 §1: 入力方式を切り替えても選んだ時刻を保持する。
        val draft = AlarmEditDraft.new(now, zone).withTime(7, 5).withInputMode(TimeInputMode.KEYBOARD)

        assertEquals(LocalTime.of(7, 5), draft.time)
        assertEquals(TimeInputMode.KEYBOARD, draft.inputMode)
    }

    @Test
    fun detectsAChangedTime() {
        val draft = AlarmEditDraft.from(alarm("a", Instant.parse("2026-12-11T03:34:00Z")), zone)

        assertTrue(draft.withTime(12, 35).timeChanged())
    }

    @Test
    fun defaultsBothVibrationSwitchesOn() {
        // AC12: 既定は両方 ON。
        val draft = AlarmEditDraft.new(now, zone)

        assertTrue(draft.vibrateNotification)
        assertTrue(draft.vibrateOverlay)
    }

    @Test
    fun limitsTheLabelToTwentyCharacters() {
        val draft = AlarmEditDraft.new(now, zone).withLabel("  " + "あ".repeat(25) + "  ")

        assertEquals(20, draft.normalizedLabel().length)
        assertEquals("あ".repeat(20), draft.normalizedLabel())
    }

    @Test
    fun previewsTheNextTriggerBeforeSaving() {
        val draft = AlarmEditDraft.new(now, zone).withTime(12, 34)

        val preview = draft.preview(now, zone)

        assertTrue(preview is EditPreview.Ready)
        preview as EditPreview.Ready
        assertEquals(Instant.parse("2026-12-10T03:34:00Z"), preview.triggerAt)
        assertEquals(LocalDate.of(2026, 12, 10), preview.localDate)
    }

    @Test
    fun previewsTomorrowWhenTheTimeHasPassed() {
        val draft = AlarmEditDraft.new(now, zone).withTime(8, 0)

        val preview = draft.preview(now, zone) as EditPreview.Ready

        // 2026-12-11 08:00 JST = 2026-12-10T23:00Z
        assertEquals(Instant.parse("2026-12-10T23:00:00Z"), preview.triggerAt)
        assertEquals(LocalDate.of(2026, 12, 11), preview.localDate)
    }

    @Test
    fun reportsADaylightSavingGap() {
        // 2026-03-08 02:30 は America/New_York に存在しない。
        val nyZone = ZoneId.of("America/New_York")
        val nyNow = Instant.parse("2026-03-07T12:00:00Z")

        val preview = AlarmEditDraft.new(nyNow, nyZone).withTime(2, 30).preview(nyNow, nyZone)

        assertTrue(preview is EditPreview.Nonexistent)
        assertEquals(LocalTime.of(3, 0), (preview as EditPreview.Nonexistent).suggestedTime)
    }

    @Test
    fun keepsTheOriginalTriggerWhenOnlyDetailsChange() {
        val before = alarm("a", Instant.parse("2026-12-11T03:34:00Z"))
        val draft = AlarmEditDraft.from(before, zone).withLabel("薬").withVibrateOverlay(false)

        assertFalse(draft.needsReschedule())

        val result = draft.toAlarm(before = before, now = now, zone = zone)
        result as EditResult.Ready

        assertEquals("occ-a", result.alarm.occurrenceId)
        assertEquals(before.triggerAt, result.alarm.triggerAt)
        assertEquals("薬", result.alarm.label)
        assertFalse(result.alarm.vibrateOverlay)
        assertEquals(now, result.alarm.updatedAt)
    }

    @Test
    fun issuesANewOccurrenceWhenTheTimeChanges() {
        val before = alarm("a", Instant.parse("2026-12-11T03:34:00Z"))
        val draft = AlarmEditDraft.from(before, zone).withTime(12, 35)

        assertTrue(draft.needsReschedule())

        val result = draft.toAlarm(before = before, now = now, zone = zone) as EditResult.Ready

        assertTrue(result.alarm.occurrenceId != before.occurrenceId)
        assertEquals("alarm-a", result.alarm.id)
        assertEquals(Instant.parse("2026-12-10T03:35:00Z"), result.alarm.triggerAt)
        assertTrue(result.alarm.enabled)
    }

    @Test
    fun rescuesAStoppedAlarmOnlyThroughAnExplicitReschedule() {
        val before = alarm("a", Instant.parse("2026-12-09T03:34:00Z"))
            .copy(state = jp.nozy.miroya.domain.AlarmState.STOPPED)

        val implicit = AlarmEditDraft.from(before, zone).withLabel("薬")
        assertTrue("停止済みは時刻を選び直さないと再利用できない", implicit.needsReschedule())

        val explicit = implicit.withTime(12, 34)
        assertTrue(explicit.needsReschedule())
        assertTrue((explicit.toAlarm(before, now, zone) as EditResult.Ready).alarm.occurrenceId != before.occurrenceId)
    }

    @Test
    fun createsANewAlarm() {
        val draft = AlarmEditDraft.new(now, zone).withTime(6, 30).withLabel("起床")

        val result = draft.toAlarm(before = null, now = now, zone = zone) as EditResult.Ready

        assertEquals("起床", result.alarm.label)
        assertEquals(Instant.parse("2026-12-10T21:30:00Z"), result.alarm.triggerAt)
        assertTrue(result.alarm.enabled)
        assertTrue(result.alarm.vibrateNotification)
    }

    @Test
    fun refusesToSaveANonexistentTime() {
        val nyZone = ZoneId.of("America/New_York")
        val nyNow = Instant.parse("2026-03-07T12:00:00Z")

        val result = AlarmEditDraft.new(nyNow, nyZone).withTime(2, 30).toAlarm(null, nyNow, nyZone)

        assertTrue(result is EditResult.NonexistentTime)
    }

    @Test
    fun detectsUnsavedChanges() {
        val before = alarm("a", Instant.parse("2026-12-11T03:34:00Z"))
        val draft = AlarmEditDraft.from(before, zone)

        assertFalse(draft.hasUnsavedChanges())
        assertTrue(draft.withLabel("薬").hasUnsavedChanges())
        assertFalse(draft.withInputMode(TimeInputMode.KEYBOARD).hasUnsavedChanges())
        assertTrue(draft.withVibrateOverlay(false).hasUnsavedChanges())
    }
}
