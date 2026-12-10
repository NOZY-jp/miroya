package jp.nozy.miroya.domain

import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/**
 * 編集・有効化・削除のルール（仕様 v0.1 §4、AC10 / AC16 / AC17）。
 *
 * Android に依存しない純粋な関数だけを置く。
 */
object AlarmRules {

    /** ラベルを前後の空白除去と 20 文字上限に正規化する。 */
    fun normalizeLabel(label: String): String = label.trim().take(Alarm.MAX_LABEL_LENGTH)

    /**
     * ラベル・振動スイッチのみの変更（AC17）。
     *
     * `id`・`occurrence_id`・`trigger_at` を維持し、`updated_at` だけを更新する。
     */
    fun withDetails(
        alarm: Alarm,
        label: String,
        vibrateNotification: Boolean,
        vibrateOverlay: Boolean,
        now: Instant,
    ): Alarm = alarm.copy(
        label = normalizeLabel(label),
        vibrateNotification = vibrateNotification,
        vibrateOverlay = vibrateOverlay,
        updatedAt = now,
    )

    /**
     * 発火日時の変更・明示的な再予約（AC17）。
     *
     * `id` は維持し、新しい `occurrence_id` を発行する。旧 `occurrence_id` の発火通知は
     * [AlarmRepository.fire] が「現在の予約ではない」として無効と判定する。
     */
    fun rescheduled(
        alarm: Alarm,
        triggerAt: Instant,
        timeZone: ZoneId,
        now: Instant,
        label: String = alarm.label,
        vibrateNotification: Boolean = alarm.vibrateNotification,
        vibrateOverlay: Boolean = alarm.vibrateOverlay,
        newOccurrenceId: () -> String = { UUID.randomUUID().toString() },
    ): Alarm = alarm.copy(
        occurrenceId = newOccurrenceId(),
        triggerAt = triggerAt,
        timeZone = timeZone,
        label = normalizeLabel(label),
        enabled = true,
        vibrateNotification = vibrateNotification,
        vibrateOverlay = vibrateOverlay,
        updatedAt = now,
        state = AlarmState.PENDING,
    )

    /** 無効化。発火日時と `occurrence_id` は維持する（AC10）。 */
    fun disabled(alarm: Alarm, now: Instant): Alarm = alarm.copy(enabled = false, updatedAt = now)

    /**
     * 再度の有効化（AC10）。
     *
     * 発火日時より前なら同じ `trigger_at`・`occurrence_id` のまま有効に戻せる。
     * 発火日時を過ぎている・停止済み・期限切れの場合は、編集画面での明示的な再予約が必要。
     */
    fun enableAgain(
        alarm: Alarm,
        now: Instant,
        @Suppress("UNUSED_PARAMETER") newOccurrenceId: () -> String = { UUID.randomUUID().toString() },
    ): EnableAgainResult {
        if (alarm.deletedAt != null) return EnableAgainResult.Deleted
        val canReuse = alarm.state == AlarmState.PENDING && alarm.triggerAt.isAfter(now)
        return if (canReuse) {
            EnableAgainResult.Enabled(alarm.copy(enabled = true, updatedAt = now))
        } else {
            EnableAgainResult.NeedsReschedule
        }
    }

    /** 論理削除（AC16）。行は残し、`deleted_at` を記録する。 */
    fun deleted(alarm: Alarm, now: Instant): Alarm = alarm.copy(deletedAt = now, updatedAt = now)
}

/** [AlarmRules.enableAgain] の結果。 */
sealed interface EnableAgainResult {
    /** 同じ `trigger_at`・`occurrence_id` のまま有効に戻せた。 */
    data class Enabled(val alarm: Alarm) : EnableAgainResult

    /** 発火日時を過ぎている・停止済み・期限切れ。編集画面で再予約する。 */
    data object NeedsReschedule : EnableAgainResult

    /** 削除済み。有効化できない。 */
    data object Deleted : EnableAgainResult
}
