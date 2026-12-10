package jp.nozy.miroya.data

import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmOccurrence
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.domain.AlarmState
import jp.nozy.miroya.domain.AlarmStorage
import java.time.Instant
import java.time.ZoneId

/**
 * Room を使った [AlarmStorage]。SQL の読み書きとドメインモデルの相互変換だけを行う。
 *
 * 振る舞いの規則（発火・停止の可否など）は [jp.nozy.miroya.domain.DefaultAlarmRepository] が持つ。
 */
class RoomAlarmStorage(private val dao: AlarmDao) : AlarmStorage {

    override suspend fun alarms(includeDeleted: Boolean): List<Alarm> =
        if (includeDeleted) {
            dao.allAlarms().map { it.toDomain(dao.occurrence(it.occurrenceId)) }
        } else {
            dao.activeAlarms().map { it.toDomain(dao.occurrence(it.occurrenceId)) }
        }

    override suspend fun alarm(id: String): Alarm? {
        val entity = dao.alarm(id) ?: return null
        return entity.toDomain(dao.occurrence(entity.occurrenceId))
    }

    override suspend fun occurrence(occurrenceId: String): AlarmOccurrence? =
        dao.occurrence(occurrenceId)?.toDomain()

    override suspend fun upsertAlarm(alarm: Alarm, createdAt: Instant) {
        dao.upsertAlarm(alarm.toEntity())
    }

    override suspend fun upsertOccurrence(occurrence: AlarmOccurrence) {
        dao.upsertOccurrence(occurrence.toEntity())
    }

    private fun AlarmEntity.toDomain(occurrence: AlarmOccurrenceEntity?): Alarm = Alarm(
        id = id,
        occurrenceId = occurrenceId,
        triggerAt = Instant.ofEpochMilli(triggerAt),
        timeZone = ZoneId.of(timeZone),
        label = label,
        enabled = enabled != 0,
        vibrateNotification = vibrateNotification != 0,
        vibrateOverlay = vibrateOverlay != 0,
        updatedAt = Instant.ofEpochMilli(updatedAt),
        deletedAt = deletedAt?.let(Instant::ofEpochMilli),
        origin = origin,
        state = occurrence?.state?.let(AlarmState::valueOf) ?: AlarmState.PENDING,
    )

    private fun AlarmOccurrenceEntity.toDomain(): AlarmOccurrence = AlarmOccurrence(
        occurrenceId = occurrenceId,
        alarmId = alarmId,
        triggerAt = Instant.ofEpochMilli(triggerAt),
        state = AlarmState.valueOf(state),
        updatedAt = Instant.ofEpochMilli(updatedAt),
        createdAt = Instant.ofEpochMilli(createdAt),
    )

    private fun Alarm.toEntity(): AlarmEntity = AlarmEntity(
        id = id,
        occurrenceId = occurrenceId,
        triggerAt = triggerAt.toEpochMilli(),
        timeZone = timeZone.id,
        label = label,
        enabled = if (enabled) 1 else 0,
        vibrateNotification = if (vibrateNotification) 1 else 0,
        vibrateOverlay = if (vibrateOverlay) 1 else 0,
        updatedAt = updatedAt.toEpochMilli(),
        deletedAt = deletedAt?.toEpochMilli(),
        origin = origin,
    )

    private fun AlarmOccurrence.toEntity(): AlarmOccurrenceEntity = AlarmOccurrenceEntity(
        occurrenceId = occurrenceId,
        alarmId = alarmId,
        triggerAt = triggerAt.toEpochMilli(),
        state = state.name,
        updatedAt = updatedAt.toEpochMilli(),
        createdAt = createdAt.toEpochMilli(),
    )
}
