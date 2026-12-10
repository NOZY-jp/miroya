package jp.nozy.miroya.domain

import java.time.Instant

/**
 * アラームの保存・発火・停止・期限切れ・論理削除の入り口（仕様 v0.1 §4.1）。
 *
 * 発火・停止は `occurrence_id` 単位。古い `occurrence_id`（再予約前の予約）や
 * 無効化・削除済みのアラームからの発火要求は [FireOutcome.STALE] として無視する（AC3 / AC17）。
 */
interface AlarmRepository {
    /** 一覧。論理削除済みは含めない。発火日時順・同時刻は登録順（AC16）。 */
    suspend fun listActive(): List<Alarm>

    suspend fun get(id: String): Alarm?

    /**
     * アラームを保存する。
     *
     * 新しい `occurrence_id` のときは予約レコードを未発火で作り、既存のときは発火日時と更新時刻だけを書き換える
     * （発火状態は [fire] / [stop] / [expire] だけが動かす）。
     */
    suspend fun save(alarm: Alarm, now: Instant)

    /** 論理削除。`deleted_at` を記録し、一覧から除外する。再削除は最初の削除時刻を維持する（AC16）。 */
    suspend fun logicalDelete(id: String, now: Instant)

    suspend fun occurrence(occurrenceId: String): AlarmOccurrence?

    /**
     * 未発火から発火中へ一度だけ遷移する（AC3）。
     *
     * [triggerAt] は発火通知が持ってきた発火日時。保存済みの予約と一致しなければ発火しない（§4.1）。
     */
    suspend fun fire(occurrenceId: String, triggerAt: Instant, now: Instant): FireOutcome

    /** 停止。重複した停止でも結果は同じ（AC3）。 */
    suspend fun stop(occurrenceId: String, now: Instant): StopOutcome

    /** 発火せずに期限を過ぎた予約を期限切れにする（AC4）。未発火以外は何もしない。 */
    suspend fun expire(occurrenceId: String, now: Instant): Boolean

    companion object {
        fun create(storage: AlarmStorage): AlarmRepository = DefaultAlarmRepository(storage)
    }
}

/** [AlarmRepository.fire] の結果。 */
enum class FireOutcome {
    /** 未発火から発火中へ遷移した。通知・表示・振動を出してよい。 */
    FIRED,

    /** すでに発火中。二重に表示・振動しない。 */
    ALREADY_FIRING,

    /** 古い予約・無効・削除済み・停止/期限切れ。何もしない。 */
    STALE,
}

/** [AlarmRepository.stop] の結果。 */
enum class StopOutcome {
    /** 停止した。 */
    STOPPED,

    /** すでに停止済み。結果は同じ（冪等）。 */
    ALREADY_STOPPED,

    /** 対象外（期限切れ・存在しない）。何もしない。 */
    IGNORED,
}
