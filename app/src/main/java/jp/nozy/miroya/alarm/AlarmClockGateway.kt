package jp.nozy.miroya.alarm

/**
 * [android.app.AlarmManager] を薄く包む境界。
 *
 * 正確なアラーム（`setAlarmClock`）の登録・取消だけを公開し、実装は [SystemAlarmClockGateway]。
 * テストではフェイクに差し替えて、呼び出し条件（登録・取消・未許可時の非登録）を検証する。
 */
interface AlarmClockGateway {
    /** `SCHEDULE_EXACT_ALARM` が許可されているか。未許可なら正確な予約は作らない。 */
    fun canScheduleExactAlarms(): Boolean

    /** 正確なアラームを登録する。同じ [AlarmRequest.occurrenceId] は置き換える。 */
    fun setAlarmClock(request: AlarmRequest)

    /** 登録済みの予約を取り消す。登録と同じ [AlarmRequest.occurrenceId] を渡す。 */
    fun cancel(request: AlarmRequest)
}
