package jp.nozy.miroya.ui.model

import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRules
import jp.nozy.miroya.domain.AlarmState
import jp.nozy.miroya.domain.SingleShotTriggerCalculator
import jp.nozy.miroya.domain.TriggerTimeResult
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

/** 時刻の入力方式。切り替えても同じ時刻を保つ（仕様 §1）。 */
enum class TimeInputMode {
    DIAL,
    KEYBOARD,
}

/** 保存前の発火日時の見込み。 */
sealed interface EditPreview {
    data class Ready(val triggerAt: Instant, val localDate: LocalDate) : EditPreview

    /** 夏時間で対象日にその時刻が無い。時刻を選び直す。 */
    data class Nonexistent(val suggestedTime: LocalTime) : EditPreview
}

/** 保存結果。 */
sealed interface EditResult {
    data class Ready(val alarm: Alarm) : EditResult
    data class NonexistentTime(val suggestedTime: LocalTime) : EditResult
}

/**
 * S2 の入力状態（仕様 §1・§4・§5、AC12 / AC17）。
 *
 * ラベル・振動だけの変更では発火日時と `occurrence_id` を維持し、時刻の変更・再予約では
 * 新しい `occurrence_id` を発行する。入力方式は保存内容に影響しない。
 */
data class AlarmEditDraft(
    val hour: Int,
    val minute: Int,
    val label: String = "",
    val vibrateNotification: Boolean = true,
    val vibrateOverlay: Boolean = true,
    val inputMode: TimeInputMode = TimeInputMode.DIAL,
    private val originalTriggerAt: Instant? = null,
    private val originalTime: LocalTime? = null,
    private val originalState: AlarmState? = null,
    private val initialTime: LocalTime? = null,
    private val initialLabel: String = "",
    private val initialVibrateNotification: Boolean = true,
    private val initialVibrateOverlay: Boolean = true,
) {

    val time: LocalTime
        get() = LocalTime.of(hour, minute)

    fun withTime(hour: Int, minute: Int): AlarmEditDraft =
        copy(hour = hour.coerceIn(0, 23), minute = minute.coerceIn(0, 59))

    fun withLabel(label: String): AlarmEditDraft =
        copy(label = label.take(MAX_INPUT_LABEL_LENGTH))

    fun withVibrateNotification(enabled: Boolean): AlarmEditDraft = copy(vibrateNotification = enabled)

    fun withVibrateOverlay(enabled: Boolean): AlarmEditDraft = copy(vibrateOverlay = enabled)

    fun withInputMode(mode: TimeInputMode): AlarmEditDraft = copy(inputMode = mode)

    /** 保存するラベル（前後の空白除去・20 文字上限）。 */
    fun normalizedLabel(): String = AlarmRules.normalizeLabel(label)

    /** 時刻を選び直したか。 */
    fun timeChanged(): Boolean = originalTime != null && originalTime != time

    /** 新しい `occurrence_id` が必要か（新規・時刻の変更・停止/期限切れの再利用）。 */
    fun needsReschedule(): Boolean = when {
        originalTriggerAt == null -> true
        originalState != null && originalState != AlarmState.PENDING -> true
        else -> timeChanged()
    }

    /** 保存前の発火日時。 */
    fun preview(now: Instant, zone: ZoneId): EditPreview =
        when (val result = calculator(now).nextTrigger(time, zone)) {
            is TriggerTimeResult.Scheduled -> EditPreview.Ready(result.triggerAt, result.localDate)
            is TriggerTimeResult.NonexistentLocalTime -> EditPreview.Nonexistent(result.suggestedTime)
        }

    /** 保存するアラームを組み立てる。 */
    fun toAlarm(
        before: Alarm?,
        now: Instant,
        zone: ZoneId,
        newOccurrenceId: () -> String = { UUID.randomUUID().toString() },
    ): EditResult {
        val preview = preview(now, zone)
        if (preview is EditPreview.Nonexistent) return EditResult.NonexistentTime(preview.suggestedTime)
        val triggerAt = (preview as EditPreview.Ready).triggerAt
        val label = normalizedLabel()

        val alarm = when {
            // 新規。
            before == null -> Alarm.create(
                triggerAt = triggerAt,
                timeZone = zone,
                label = label,
                now = now,
                newOccurrenceId = newOccurrenceId,
            ).copy(vibrateNotification = vibrateNotification, vibrateOverlay = vibrateOverlay)

            // 時刻を変えた・停止済みなどの再利用・発火日時が過ぎている（AC10 / AC17）。
            needsReschedule() || !before.triggerAt.isAfter(now) -> AlarmRules.rescheduled(
                alarm = before,
                triggerAt = triggerAt,
                timeZone = zone,
                now = now,
                label = label,
                vibrateNotification = vibrateNotification,
                vibrateOverlay = vibrateOverlay,
                newOccurrenceId = newOccurrenceId,
            )

            // ラベル・振動だけの変更（AC17）。
            else -> AlarmRules.withDetails(
                alarm = before,
                label = label,
                vibrateNotification = vibrateNotification,
                vibrateOverlay = vibrateOverlay,
                now = now,
            )
        }

        return EditResult.Ready(alarm)
    }

    /** 戻る操作で破棄確認を出すか。 */
    fun hasUnsavedChanges(): Boolean =
        time != (initialTime ?: time) ||
            normalizedLabel() != initialLabel ||
            vibrateNotification != initialVibrateNotification ||
            vibrateOverlay != initialVibrateOverlay

    companion object {
        /** 入力中に許す文字数。保存時に 20 文字へ丸める。 */
        const val MAX_INPUT_LABEL_LENGTH = 40

        /** 新規: 1 時間後を初期値にする。 */
        fun new(now: Instant, zone: ZoneId): AlarmEditDraft {
            val initial = now.atZone(zone).toLocalTime().plusHours(1).withSecond(0).withNano(0)
            return AlarmEditDraft(
                hour = initial.hour,
                minute = initial.minute,
                inputMode = TimeInputMode.DIAL,
                initialTime = initial,
            )
        }

        /** 既存: 現在のタイムゾーンでの表示時刻を初期値にする。 */
        fun from(alarm: Alarm, zone: ZoneId): AlarmEditDraft {
            val time = alarm.localDateTimeIn(zone).toLocalTime()
            return AlarmEditDraft(
                hour = time.hour,
                minute = time.minute,
                label = alarm.label,
                vibrateNotification = alarm.vibrateNotification,
                vibrateOverlay = alarm.vibrateOverlay,
                originalTriggerAt = alarm.triggerAt,
                originalTime = time,
                originalState = alarm.state,
                initialTime = time,
                initialLabel = alarm.label,
                initialVibrateNotification = alarm.vibrateNotification,
                initialVibrateOverlay = alarm.vibrateOverlay,
            )
        }

        private fun calculator(now: Instant): SingleShotTriggerCalculator =
            SingleShotTriggerCalculator(Clock.fixed(now, ZoneOffset.UTC))
    }
}
