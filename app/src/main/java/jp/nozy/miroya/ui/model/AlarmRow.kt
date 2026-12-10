package jp.nozy.miroya.ui.model

import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** S1 の各行に出す日付・状態の種類。文言は画面側で文字列リソースに変換する。 */
enum class AlarmScheduleLabel {
    TODAY,
    TOMORROW,
    DATE,
    STOPPED,
    EXPIRED,
    /** 発火前に無効にした行。「停止済み」（鳴って止めた）とは区別する。 */
    OFF,
    NOT_SCHEDULED,
}

/** S1 の 1 行。 */
data class AlarmRow(
    val alarm: Alarm,
    val timeText: String,
    val dateText: String?,
    val schedule: AlarmScheduleLabel,
    val isFiring: Boolean,
    val isHighlighted: Boolean = false,
)

/**
 * 一覧行の組み立て（仕様 §1、AC2 / AC6 / AC16）。
 *
 * 時刻は現在のタイムゾーンで表示し（AC4）、発火中・停止済み・期限切れ・予約できていない状態を
 * それぞれ区別できるようにする。Android に依存しないので単体テストで固定できる。
 */
object AlarmRows {

    private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d(E)", Locale.JAPAN)

    fun build(
        alarms: List<Alarm>,
        now: Instant,
        zone: ZoneId,
        unscheduledOccurrenceIds: Set<String> = emptySet(),
        highlightOccurrenceId: String? = null,
    ): List<AlarmRow> {
        val today = now.atZone(zone).toLocalDate()
        return alarms.map { alarm -> row(alarm, today, zone, unscheduledOccurrenceIds, highlightOccurrenceId) }
    }

    private fun row(
        alarm: Alarm,
        today: LocalDate,
        zone: ZoneId,
        unscheduled: Set<String>,
        highlightOccurrenceId: String?,
    ): AlarmRow {
        val isFiring = alarm.state == AlarmState.FIRING
        val date = alarm.triggerAt.atZone(zone).toLocalDate()

        val schedule = when {
            // 発火中は停止ボタンで示すので、無効・停止済みの文言は出さない。
            isFiring -> dayLabel(date, today)
            alarm.state == AlarmState.STOPPED -> AlarmScheduleLabel.STOPPED
            alarm.state == AlarmState.EXPIRED -> AlarmScheduleLabel.EXPIRED
            !alarm.enabled -> AlarmScheduleLabel.OFF
            alarm.occurrenceId in unscheduled -> AlarmScheduleLabel.NOT_SCHEDULED
            else -> dayLabel(date, today)
        }

        return AlarmRow(
            alarm = alarm,
            timeText = TIME_FORMAT.format(alarm.triggerAt.atZone(zone)),
            dateText = if (schedule == AlarmScheduleLabel.DATE) DATE_FORMAT.format(date) else null,
            schedule = schedule,
            isFiring = isFiring,
            isHighlighted = highlightOccurrenceId != null && highlightOccurrenceId == alarm.occurrenceId,
        )
    }

    private fun dayLabel(date: LocalDate, today: LocalDate): AlarmScheduleLabel = when (date) {
        today -> AlarmScheduleLabel.TODAY
        today.plusDays(1) -> AlarmScheduleLabel.TOMORROW
        else -> AlarmScheduleLabel.DATE
    }
}
