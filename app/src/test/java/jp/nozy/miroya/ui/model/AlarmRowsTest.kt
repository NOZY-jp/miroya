package jp.nozy.miroya.ui.model

import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * S1 の一覧行の組み立て（仕様 §1、AC2 / AC6 / AC16）。
 *
 * 時刻・日付・状態の文言を View から切り離して決める。
 */
class AlarmRowsTest {

    private val zone = ZoneId.of("Asia/Tokyo")

    /** 2026-12-10 09:00 JST。 */
    private val now = Instant.parse("2026-12-10T00:00:00Z")

    private fun alarm(
        id: String,
        triggerAt: Instant,
        state: AlarmState = AlarmState.PENDING,
        enabled: Boolean = true,
        label: String = "",
    ) = Alarm(
        id = "alarm-$id",
        occurrenceId = "occ-$id",
        triggerAt = triggerAt,
        timeZone = zone,
        label = label,
        enabled = enabled,
        state = state,
    )

    private fun build(
        alarms: List<Alarm>,
        unscheduled: Set<String> = emptySet(),
        highlight: String? = null,
    ) = AlarmRows.build(
        alarms = alarms,
        now = now,
        zone = zone,
        unscheduledOccurrenceIds = unscheduled,
        highlightOccurrenceId = highlight,
    )

    @Test
    fun showsTimeInTheDevicesZone() {
        // 2026-12-10T03:00:00Z = 12:00 JST
        val row = build(listOf(alarm("a", Instant.parse("2026-12-10T03:00:00Z")))).single()

        assertEquals("12:00", row.timeText)
    }

    @Test
    fun labelsTodaysAndTomorrowsAlarms() {
        val rows = build(
            listOf(
                alarm("today", Instant.parse("2026-12-10T03:00:00Z")),
                alarm("tomorrow", Instant.parse("2026-12-11T03:00:00Z")),
            ),
        )

        assertEquals(AlarmScheduleLabel.TODAY, rows[0].schedule)
        assertEquals(AlarmScheduleLabel.TOMORROW, rows[1].schedule)
        assertNull(rows[0].dateText)
    }

    @Test
    fun showsTheDateForLaterAlarms() {
        // 2026-12-25 は金曜日。
        val row = build(listOf(alarm("later", Instant.parse("2026-12-25T03:00:00Z")))).single()

        assertEquals(AlarmScheduleLabel.DATE, row.schedule)
        assertEquals("12/25(金)", row.dateText)
    }

    @Test
    fun marksDisabledStoppedAndExpiredRows() {
        val rows = build(
            listOf(
                alarm("disabled", Instant.parse("2026-12-10T03:00:00Z"), enabled = false),
                alarm("stopped", Instant.parse("2026-12-10T03:00:00Z"), state = AlarmState.STOPPED),
                alarm("expired", Instant.parse("2026-12-09T03:00:00Z"), state = AlarmState.EXPIRED),
            ),
        )

        // 一度も鳴っていない無効な行を「停止済み」と呼ばない（鳴って止めた行と区別する）。
        assertEquals(AlarmScheduleLabel.OFF, rows[0].schedule)
        assertEquals(AlarmScheduleLabel.STOPPED, rows[1].schedule)
        assertEquals(AlarmScheduleLabel.EXPIRED, rows[2].schedule)
    }

    @Test
    fun keepsExpiredBeforeOffWhenTheRowIsAlsoDisabled() {
        // 期限切れは理由が違うので、無効化より優先して示す。
        val row = build(
            listOf(
                alarm(
                    "expired",
                    Instant.parse("2026-12-09T03:00:00Z"),
                    state = AlarmState.EXPIRED,
                    enabled = false,
                ),
            ),
        ).single()

        assertEquals(AlarmScheduleLabel.EXPIRED, row.schedule)
    }

    @Test
    fun showsOffForARowThatWasTurnedOffBeforeFiring() {
        val row = build(
            listOf(alarm("off", Instant.parse("2026-12-10T03:00:00Z"), enabled = false)),
        ).single()

        assertEquals(AlarmScheduleLabel.OFF, row.schedule)
        // 時刻そのものは出し続ける。
        assertEquals("12:00", row.timeText)
    }

    @Test
    fun marksAlarmsThatCouldNotBeScheduled() {
        // AC6: 正確なアラームが未許可で予約できなかった 1 件。
        val row = build(
            listOf(alarm("a", Instant.parse("2026-12-10T03:00:00Z"))),
            unscheduled = setOf("occ-a"),
        ).single()

        assertEquals(AlarmScheduleLabel.NOT_SCHEDULED, row.schedule)
    }

    @Test
    fun marksTheFiringRow() {
        // AC2 / AC9: 発火中の行には停止ボタンを出す。
        val rows = build(
            listOf(
                alarm("firing", Instant.parse("2026-12-10T00:00:00Z"), state = AlarmState.FIRING),
                alarm("pending", Instant.parse("2026-12-11T03:00:00Z")),
            ),
        )

        assertTrue(rows[0].isFiring)
        assertFalse(rows[1].isFiring)
    }

    @Test
    fun stopsShowingTheDisabledStateForFiringRows() {
        // 発火中は停止ボタンで示すので「停止済み」は出さない。
        val row = build(
            listOf(alarm("firing", Instant.parse("2026-12-10T00:00:00Z"), state = AlarmState.FIRING, enabled = false)),
        ).single()

        assertTrue(row.isFiring)
        assertEquals(AlarmScheduleLabel.TODAY, row.schedule)
    }

    @Test
    fun highlightsOnlyTheSavedRow() {
        val rows = build(
            listOf(
                alarm("a", Instant.parse("2026-12-10T03:00:00Z")),
                alarm("b", Instant.parse("2026-12-11T03:00:00Z")),
            ),
            highlight = "occ-b",
        )

        assertFalse(rows[0].isHighlighted)
        assertTrue(rows[1].isHighlighted)
    }

    @Test
    fun keepsTheOrderFromTheRepository() {
        val rows = build(
            listOf(
                alarm("first", Instant.parse("2026-12-10T03:00:00Z")),
                alarm("second", Instant.parse("2026-12-11T03:00:00Z")),
            ),
        )

        assertEquals(listOf("occ-first", "occ-second"), rows.map { it.alarm.occurrenceId })
    }
}
