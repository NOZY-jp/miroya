package jp.nozy.miroya.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/**
 * 単発発火日時の計算（仕様 v0.1 §4）を固定する。
 *
 * - 保存時点の端末タイムゾーンで次に来る日を選ぶ（今日すでに過ぎていれば翌日）
 * - 夏時間で同じ時刻が 2 回あるときは、現在より後の早い方
 * - 対象日にその時刻が存在しないときはエラーを返す
 */
class SingleShotTriggerCalculatorTest {

    private fun clockAt(local: LocalDateTime, zone: ZoneId): Clock =
        Clock.fixed(local.atZone(zone).toInstant(), zone)

    /** 夏時間の重複時刻は LocalDateTime から一意に決まらないため、UTC の瞬間で時計を作る。 */
    private fun clockAtInstant(instant: String, zone: ZoneId): Clock =
        Clock.fixed(Instant.parse(instant), zone)

    private fun scheduled(result: TriggerTimeResult): TriggerTimeResult.Scheduled {
        assertTrue("Scheduled を期待したが $result", result is TriggerTimeResult.Scheduled)
        return result as TriggerTimeResult.Scheduled
    }

    @Test
    fun nextTrigger_whenTimeIsLaterToday_usesToday() {
        val zone = ZoneId.of("Asia/Tokyo")
        val calculator = SingleShotTriggerCalculator(clockAt(LocalDateTime.of(2026, 12, 10, 7, 30), zone))

        val result = scheduled(calculator.nextTrigger(LocalTime.of(9, 0), zone))

        assertEquals(ZonedDateTime.of(2026, 12, 10, 9, 0, 0, 0, zone).toInstant(), result.triggerAt)
        assertEquals(zone, result.zone)
        assertEquals(LocalDate.of(2026, 12, 10), result.localDate)
    }

    @Test
    fun nextTrigger_whenTimeHasPassedToday_usesTomorrow() {
        val zone = ZoneId.of("Asia/Tokyo")
        val calculator = SingleShotTriggerCalculator(clockAt(LocalDateTime.of(2026, 12, 10, 7, 30), zone))

        val result = scheduled(calculator.nextTrigger(LocalTime.of(6, 0), zone))

        assertEquals(ZonedDateTime.of(2026, 12, 11, 6, 0, 0, 0, zone).toInstant(), result.triggerAt)
        assertEquals(LocalDate.of(2026, 12, 11), result.localDate)
    }

    @Test
    fun nextTrigger_whenTimeIsExactlyNow_usesTomorrow() {
        val zone = ZoneId.of("Asia/Tokyo")
        val calculator = SingleShotTriggerCalculator(clockAt(LocalDateTime.of(2026, 12, 10, 7, 30), zone))

        val result = scheduled(calculator.nextTrigger(LocalTime.of(7, 30), zone))

        assertEquals(ZonedDateTime.of(2026, 12, 11, 7, 30, 0, 0, zone).toInstant(), result.triggerAt)
    }

    @Test
    fun nextTrigger_storesTriggerAsUtcInstantForTheInputZone() {
        val zone = ZoneId.of("Asia/Tokyo")
        val calculator = SingleShotTriggerCalculator(clockAt(LocalDateTime.of(2026, 12, 10, 7, 30), zone))

        val result = scheduled(calculator.nextTrigger(LocalTime.of(9, 0), zone))

        // 2026-12-10 09:00 JST = 2026-12-10T00:00Z
        assertEquals(Instant.parse("2026-12-10T00:00:00Z"), result.triggerAt)
    }

    @Test
    fun nextTrigger_inDstOverlap_usesEarlierInstantAfterNow() {
        // 2024-11-03 の America/New_York は 02:00 に 01:00 へ戻り、01:30 が 2 回ある。
        val zone = ZoneId.of("America/New_York")
        val calculator = SingleShotTriggerCalculator(
            clockAt(LocalDateTime.of(2024, 11, 3, 0, 30), zone),
        )

        val result = scheduled(calculator.nextTrigger(LocalTime.of(1, 30), zone))

        // 1 回目の 01:30 EDT = 05:30Z。現在（04:30Z）より後の早い方。
        assertEquals(Instant.parse("2024-11-03T05:30:00Z"), result.triggerAt)
        assertEquals(ZoneOffset.ofHours(-4), result.triggerAt.atZone(zone).offset)
    }

    @Test
    fun nextTrigger_inDstOverlap_afterFirstPass_usesSecondPass() {
        // 2024-11-03 01:45 EST（06:45Z）時点では、01:30 の 2 回（05:30Z / 06:30Z）とも過ぎている。
        val zone = ZoneId.of("America/New_York")
        val calculator = SingleShotTriggerCalculator(clockAtInstant("2024-11-03T06:45:00Z", zone))

        val result = scheduled(calculator.nextTrigger(LocalTime.of(1, 30), zone))

        // 2 回目の 01:30 EST = 06:30Z も過ぎているため、翌日 01:30 EST（2024-11-04T06:30Z）。
        assertEquals(Instant.parse("2024-11-04T06:30:00Z"), result.triggerAt)
    }

    @Test
    fun nextTrigger_whenTargetDayHasNoSuchTime_returnsErrorWithSuggestion() {
        // 2024-03-10 の America/New_York は 02:00 から 03:00 へ飛ぶため 02:30 が存在しない。
        val zone = ZoneId.of("America/New_York")
        val calculator = SingleShotTriggerCalculator(
            clockAt(LocalDateTime.of(2024, 3, 9, 22, 0), zone),
        )

        val result = calculator.nextTrigger(LocalTime.of(2, 30), zone)

        assertTrue("NonexistentLocalTime を期待したが $result", result is TriggerTimeResult.NonexistentLocalTime)
        val error = result as TriggerTimeResult.NonexistentLocalTime
        assertEquals(LocalDate.of(2024, 3, 10), error.localDate)
        assertEquals(LocalTime.of(2, 30), error.localTime)
        assertEquals(zone, error.zone)
        // 選び直しの案内に使える、飛んだ先の時刻。
        assertEquals(LocalTime.of(3, 0), error.suggestedTime)
    }

    @Test
    fun nextTrigger_whenTodayIsTheGapDay_usesTheNextDay() {
        // 2024-03-10 05:00 EDT 時点では今日の 02:30 は存在しないので、翌日の 02:30 を使う。
        val zone = ZoneId.of("America/New_York")
        val calculator = SingleShotTriggerCalculator(
            clockAt(LocalDateTime.of(2024, 3, 10, 5, 0), zone),
        )

        val result = scheduled(calculator.nextTrigger(LocalTime.of(2, 30), zone))

        assertEquals(Instant.parse("2024-03-11T06:30:00Z"), result.triggerAt)
        assertEquals(LocalDate.of(2024, 3, 11), result.localDate)
    }

    @Test
    fun nextTrigger_sameInstantDifferentDisplayAfterTimeZoneChange() {
        // AC4: 保存後にタイムゾーンが変わっても発火の瞬間は変わらず、表示時刻だけが変わる。
        val tokyo = ZoneId.of("Asia/Tokyo")
        val calculator = SingleShotTriggerCalculator(clockAt(LocalDateTime.of(2026, 12, 10, 7, 30), tokyo))

        val triggerAt = scheduled(calculator.nextTrigger(LocalTime.of(9, 0), tokyo)).triggerAt

        val alarm = Alarm(
            id = "alarm-1",
            occurrenceId = "occ-1",
            triggerAt = triggerAt,
            timeZone = tokyo,
            label = "",
            state = AlarmState.PENDING,
        )

        assertEquals(LocalDateTime.of(2026, 12, 10, 9, 0), alarm.localDateTimeIn(tokyo))
        assertEquals(LocalDateTime.of(2026, 12, 10, 1, 0), alarm.localDateTimeIn(ZoneId.of("Europe/Berlin")))
        assertEquals(LocalDateTime.of(2026, 12, 9, 19, 0), alarm.localDateTimeIn(ZoneId.of("America/New_York")))
        // 発火の瞬間そのものは動かない。
        assertEquals(triggerAt, alarm.triggerAt)
        assertEquals(triggerAt.toEpochMilli(), alarm.triggerAtMillis())
    }
}
