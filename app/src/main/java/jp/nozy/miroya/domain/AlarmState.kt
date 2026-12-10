package jp.nozy.miroya.domain

/**
 * 1 回分の予約（`occurrence_id`）の状態。仕様 v0.1 §4.1。
 *
 * 待機中のアラームも [FIRING] として記録する（同時刻に複数件が発火したとき、表示していない件も含めて発火中とする）。
 */
enum class AlarmState {
    /** 未発火。 */
    PENDING,

    /** 発火中（待機中含む）。 */
    FIRING,

    /** 停止済み。再利用は明示的な再予約で新しい occurrence_id を作る。 */
    STOPPED,

    /** 期限切れ。発火せずに発火日時を過ぎた。 */
    EXPIRED,
}
