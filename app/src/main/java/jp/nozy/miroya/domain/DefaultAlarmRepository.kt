package jp.nozy.miroya.domain

import java.time.Instant

/**
 * [AlarmRepository] の既定実装。振る舞いの規則はここに集約し、保存は [AlarmStorage] に任せる。
 */
class DefaultAlarmRepository(private val storage: AlarmStorage) : AlarmRepository {

    override suspend fun listActive(): List<Alarm> = storage.alarms(includeDeleted = false)

    override suspend fun get(id: String): Alarm? = storage.alarm(id)

    override suspend fun save(alarm: Alarm, now: Instant) {
        val existing = storage.occurrence(alarm.occurrenceId)
        // 予約レコードはアラーム行を親に持つため、親を先に書く。
        storage.upsertAlarm(alarm, createdAt = now)
        if (existing == null) {
            storage.upsertOccurrence(
                AlarmOccurrence(
                    occurrenceId = alarm.occurrenceId,
                    alarmId = alarm.id,
                    triggerAt = alarm.triggerAt,
                    state = alarm.state,
                    updatedAt = now,
                    createdAt = now,
                ),
            )
        } else {
            // 発火状態は fire / stop / expire だけが動かす。編集の保存では日時と更新時刻のみ。
            storage.upsertOccurrence(
                existing.copy(triggerAt = alarm.triggerAt, updatedAt = now),
            )
        }
    }

    override suspend fun logicalDelete(id: String, now: Instant) {
        val alarm = storage.alarm(id) ?: return
        if (alarm.deletedAt != null) return
        storage.upsertAlarm(alarm.copy(deletedAt = now, updatedAt = now), createdAt = now)
    }

    override suspend fun occurrence(occurrenceId: String): AlarmOccurrence? =
        storage.occurrence(occurrenceId)

    override suspend fun fire(occurrenceId: String, triggerAt: Instant, now: Instant): FireOutcome {
        val occurrence = storage.occurrence(occurrenceId) ?: return FireOutcome.STALE
        val alarm = storage.alarm(occurrence.alarmId) ?: return FireOutcome.STALE

        // §4.1: 無効化や削除の直後に古い通知が届いても発火しない。再予約前の予約も無効。
        if (alarm.deletedAt != null) return FireOutcome.STALE
        if (!alarm.enabled) return FireOutcome.STALE
        if (alarm.occurrenceId != occurrenceId) return FireOutcome.STALE
        // 保存済みの発火日時と届いた発火日時が違えば、取り違えた通知として発火しない。
        if (occurrence.triggerAt != triggerAt || alarm.triggerAt != triggerAt) return FireOutcome.STALE

        return when (occurrence.state) {
            AlarmState.PENDING -> {
                storage.upsertOccurrence(occurrence.copy(state = AlarmState.FIRING, updatedAt = now))
                FireOutcome.FIRED
            }

            AlarmState.FIRING -> FireOutcome.ALREADY_FIRING
            AlarmState.STOPPED, AlarmState.EXPIRED -> FireOutcome.STALE
        }
    }

    override suspend fun stop(occurrenceId: String, now: Instant): StopOutcome {
        val occurrence = storage.occurrence(occurrenceId) ?: return StopOutcome.IGNORED

        return when (occurrence.state) {
            AlarmState.PENDING, AlarmState.FIRING -> {
                storage.upsertOccurrence(occurrence.copy(state = AlarmState.STOPPED, updatedAt = now))
                StopOutcome.STOPPED
            }

            AlarmState.STOPPED -> StopOutcome.ALREADY_STOPPED
            AlarmState.EXPIRED -> StopOutcome.IGNORED
        }
    }

    override suspend fun expire(occurrenceId: String, now: Instant): Boolean {
        val occurrence = storage.occurrence(occurrenceId) ?: return false
        if (occurrence.state != AlarmState.PENDING) return false
        storage.upsertOccurrence(occurrence.copy(state = AlarmState.EXPIRED, updatedAt = now))
        return true
    }
}
