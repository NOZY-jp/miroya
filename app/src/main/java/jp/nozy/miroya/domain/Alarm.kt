package jp.nozy.miroya.domain

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

/**
 * アラーム 1 件（保存形式 §4.1 の 11 列に対応）。
 *
 * [occurrenceId] は「1 回分の予約」を識別する。ラベルや振動のみの変更では維持し、
 * 発火日時の変更・明示的な再予約で新しく発行する。
 *
 * 発火の瞬間 [triggerAt] は保存した時点で確定し、タイムゾーンが変わっても動かさない（AC4）。
 * 表示時刻は [localDateTimeIn] で現在のタイムゾーンから算出する。
 */
data class Alarm(
    val id: String,
    val occurrenceId: String,
    val triggerAt: Instant,
    val timeZone: ZoneId,
    val label: String = "",
    val enabled: Boolean = true,
    val vibrateNotification: Boolean = true,
    val vibrateOverlay: Boolean = true,
    val updatedAt: Instant = Instant.EPOCH,
    val deletedAt: Instant? = null,
    val origin: String = ORIGIN_LOCAL,
    val state: AlarmState = AlarmState.PENDING,
) {
    /** ラベルの上限文字数（仕様 §4.1）。 */
    companion object {
        const val MAX_LABEL_LENGTH = 20

        /** v0.1 の `origin` は端末内で作ったものだけ。 */
        const val ORIGIN_LOCAL = "local"

        fun create(
            triggerAt: Instant,
            timeZone: ZoneId,
            label: String = "",
            now: Instant,
            newId: () -> String = { UUID.randomUUID().toString() },
            newOccurrenceId: () -> String = { UUID.randomUUID().toString() },
        ): Alarm = Alarm(
            id = newId(),
            occurrenceId = newOccurrenceId(),
            triggerAt = triggerAt,
            timeZone = timeZone,
            label = AlarmRules.normalizeLabel(label),
            updatedAt = now,
        )
    }

    /** 発火日時（UTC epoch ms）。保存形式と同じ単位。 */
    fun triggerAtMillis(): Long = triggerAt.toEpochMilli()

    /** 現在のタイムゾーンでの表示日時（AC4）。 */
    fun localDateTimeIn(zone: ZoneId): LocalDateTime = triggerAt.atZone(zone).toLocalDateTime()

    /**
     * これから発火しうる有効な予約か。無効化・論理削除・停止済み・期限切れ・発火日時超過は false。
     */
    fun isActive(now: Instant): Boolean =
        enabled &&
            deletedAt == null &&
            (state == AlarmState.PENDING || state == AlarmState.FIRING) &&
            triggerAt.isAfter(now)
}
