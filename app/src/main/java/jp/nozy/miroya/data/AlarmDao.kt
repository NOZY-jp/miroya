package jp.nozy.miroya.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface AlarmDao {

    @Query("SELECT * FROM alarms WHERE id = :id")
    suspend fun alarm(id: String): AlarmEntity?

    @Query("SELECT * FROM alarms ORDER BY trigger_at ASC, id ASC")
    suspend fun allAlarms(): List<AlarmEntity>

    /** 一覧用。論理削除は除外し、発火日時順・同時刻は登録順に並べる。 */
    @Query(
        """
        SELECT a.* FROM alarms AS a
        INNER JOIN alarm_occurrences AS o ON o.occurrence_id = a.occurrence_id
        WHERE a.deleted_at IS NULL
        ORDER BY a.trigger_at ASC, o.created_at ASC
        """,
    )
    suspend fun activeAlarms(): List<AlarmEntity>

    @Query("SELECT * FROM alarm_occurrences WHERE occurrence_id = :occurrenceId")
    suspend fun occurrence(occurrenceId: String): AlarmOccurrenceEntity?

    @Query("SELECT * FROM alarm_occurrences WHERE alarm_id = :alarmId ORDER BY created_at ASC")
    suspend fun occurrencesForAlarm(alarmId: String): List<AlarmOccurrenceEntity>

    @Upsert
    suspend fun upsertAlarm(entity: AlarmEntity)

    @Upsert
    suspend fun upsertOccurrence(entity: AlarmOccurrenceEntity)
}
