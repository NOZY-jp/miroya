package jp.nozy.miroya.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 1 回分の予約の状態（仕様 v0.1 §4.1）。`occurrence_id` ごとに永続化する。
 *
 * 再予約すると新しい行が増え、旧 `occurrence_id` の行はそのまま残る。発火要求が来たときに
 * 「アラームの現在の `occurrence_id` と一致するか」「状態が未発火か」で有効・無効を判定できる。
 */
@Entity(
    tableName = "alarm_occurrences",
    foreignKeys = [
        ForeignKey(
            entity = AlarmEntity::class,
            parentColumns = ["id"],
            childColumns = ["alarm_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("alarm_id"), Index("state")],
)
data class AlarmOccurrenceEntity(
    @PrimaryKey
    @ColumnInfo(name = "occurrence_id")
    val occurrenceId: String,

    @ColumnInfo(name = "alarm_id")
    val alarmId: String,

    @ColumnInfo(name = "trigger_at")
    val triggerAt: Long,

    /** [jp.nozy.miroya.domain.AlarmState] の名前（PENDING / FIRING / STOPPED / EXPIRED）。 */
    @ColumnInfo(name = "state")
    val state: String,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,

    /** 登録順（同時刻の並び順）に使う。再予約では変わらない。 */
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
)
