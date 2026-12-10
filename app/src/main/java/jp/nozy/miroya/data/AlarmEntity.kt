package jp.nozy.miroya.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * アラームの保存形式（仕様 v0.1 §4.1 の 11 列そのもの）。
 *
 * 発火状態は [AlarmOccurrenceEntity] が持つ（`occurrence_id` ごとに記録する）。
 */
@Entity(
    tableName = "alarms",
    indices = [Index("trigger_at"), Index("deleted_at"), Index("occurrence_id")],
)
data class AlarmEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "occurrence_id")
    val occurrenceId: String,

    /** 発火日時（UTC epoch ms）。 */
    @ColumnInfo(name = "trigger_at")
    val triggerAt: Long,

    /** 入力に使った IANA タイムゾーン ID。 */
    @ColumnInfo(name = "time_zone")
    val timeZone: String,

    /** 任意ラベル（20 文字まで）。 */
    @ColumnInfo(name = "label")
    val label: String,

    /** 1 = 有効 / 0 = 無効。 */
    @ColumnInfo(name = "enabled")
    val enabled: Int,

    @ColumnInfo(name = "vibrate_notification")
    val vibrateNotification: Int,

    @ColumnInfo(name = "vibrate_overlay")
    val vibrateOverlay: Int,

    /** 更新時刻（UTC epoch ms）。 */
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,

    /** 論理削除の墓石。NULL 以外は一覧から除外する。 */
    @ColumnInfo(name = "deleted_at")
    val deletedAt: Long?,

    /** v0.1 は "local"。 */
    @ColumnInfo(name = "origin")
    val origin: String,
)
