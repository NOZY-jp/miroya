package jp.nozy.miroya.alarm

import java.time.Instant

/**
 * OS（AlarmManager）に渡す 1 回分の予約。`occurrence_id` が予約の識別子になる。
 *
 * 同じ `occurrence_id` の登録は置き換え、取消は同じ `occurrence_id` で行う。
 */
data class AlarmRequest(
    val alarmId: String,
    val occurrenceId: String,
    val triggerAt: Instant,
    val label: String,
)
