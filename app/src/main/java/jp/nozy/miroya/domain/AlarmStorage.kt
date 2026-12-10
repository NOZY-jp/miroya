package jp.nozy.miroya.domain

import java.time.Instant

/**
 * アラームと予約状態の保存先（ポート）。
 *
 * 本番は Room（SQLite）、テストはメモリ内実装を使う。振る舞いの規則は [AlarmRepository] 側に置き、
 * この層は読み書きだけを担当する。
 */
interface AlarmStorage {
    /** 一覧用。[includeDeleted] が false なら `deleted_at IS NULL` のみ。発火日時順・同時刻は登録順。 */
    suspend fun alarms(includeDeleted: Boolean): List<Alarm>

    suspend fun alarm(id: String): Alarm?

    suspend fun occurrence(occurrenceId: String): AlarmOccurrence?

    /** アラームの 11 列を保存する（存在しなければ作成）。 */
    suspend fun upsertAlarm(alarm: Alarm, createdAt: Instant)

    /** 予約レコードを保存する（存在しなければ作成）。 */
    suspend fun upsertOccurrence(occurrence: AlarmOccurrence)
}
