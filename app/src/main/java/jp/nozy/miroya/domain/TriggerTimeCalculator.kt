package jp.nozy.miroya.domain

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * 単発発火日時の計算結果（仕様 v0.1 §4）。
 */
sealed interface TriggerTimeResult {
    /** 次に来る日時が決まった。 */
    data class Scheduled(
        val triggerAt: Instant,
        val zone: ZoneId,
        val localDate: LocalDate,
    ) : TriggerTimeResult

    /**
     * 夏時間で対象日にその時刻が存在しない。時刻の選び直しを案内する。
     *
     * [suggestedTime] は飛んだ先の時刻（例: 02:30 が無い日は 03:00）。
     */
    data class NonexistentLocalTime(
        val zone: ZoneId,
        val localDate: LocalDate,
        val localTime: LocalTime,
        val suggestedTime: LocalTime,
    ) : TriggerTimeResult
}

/**
 * 保存時点の端末タイムゾーンで「次に来る」単発の発火日時を決める。
 *
 * - 入力時刻が今日すでに過ぎていれば翌日（ちょうど現在時刻も過ぎたものとして翌日）
 * - 夏時間で同じ時刻が 2 回来るときは、現在より後の早い方
 * - 対象日にその時刻が存在しないときは [TriggerTimeResult.NonexistentLocalTime]
 * - 今日の時刻が夏時間で消えているときは翌日以降で探す
 *
 * 決めた [TriggerTimeResult.Scheduled.triggerAt] は保存後に動かさない（AC4）。
 */
class SingleShotTriggerCalculator(private val clock: Clock) {

    fun nextTrigger(localTime: LocalTime, zone: ZoneId): TriggerTimeResult {
        val now = clock.instant()
        val today = now.atZone(zone).toLocalDate()

        // 今日・明日・明後日まで見れば、夏時間の欠損があっても必ず候補が見つかる。
        for (dayOffset in 0L..2L) {
            val date = today.plusDays(dayOffset)
            val localDateTime = LocalDateTime.of(date, localTime)
            val offsets = zone.rules.getValidOffsets(localDateTime)

            if (offsets.isEmpty()) {
                // 今日の時刻が夏時間で存在しない場合は翌日以降で探す。翌日以降なら選び直しを案内する。
                if (dayOffset == 0L) continue
                return TriggerTimeResult.NonexistentLocalTime(
                    zone = zone,
                    localDate = date,
                    localTime = localTime,
                    suggestedTime = suggestedTimeAfterGap(zone, localDateTime, localTime),
                )
            }

            val next = offsets
                .map { localDateTime.toInstant(it) }
                .sorted()
                .firstOrNull { it.isAfter(now) }

            if (next != null) {
                return TriggerTimeResult.Scheduled(triggerAt = next, zone = zone, localDate = date)
            }
        }

        error("単発の発火日時を決められませんでした: zone=$zone, localTime=$localTime")
    }

    private fun suggestedTimeAfterGap(
        zone: ZoneId,
        localDateTime: LocalDateTime,
        fallback: LocalTime,
    ): LocalTime = zone.rules.getTransition(localDateTime)?.dateTimeAfter?.toLocalTime() ?: fallback
}
