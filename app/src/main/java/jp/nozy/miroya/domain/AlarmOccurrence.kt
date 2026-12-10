package jp.nozy.miroya.domain

import java.time.Instant

/**
 * 1 回分の予約（`occurrence_id`）の永続化レコード。仕様 v0.1 §4.1 の「発火状態」を保持する。
 *
 * [createdAt] は同時刻の並び順（登録順）に使う。
 */
data class AlarmOccurrence(
    val occurrenceId: String,
    val alarmId: String,
    val triggerAt: Instant,
    val state: AlarmState,
    val updatedAt: Instant,
    val createdAt: Instant,
)
