package jp.nozy.miroya.alarm

/**
 * テスト用の [AlarmClockGateway]。AlarmManager と同じく「同じ予約（occurrence_id）は置き換える」動きにする。
 */
class FakeAlarmClockGateway(
    var exactAlarmAllowed: Boolean = true,
) : AlarmClockGateway {

    /** 登録中の予約（occurrence_id → リクエスト）。同じ occurrence_id は置き換わる。 */
    val scheduled = LinkedHashMap<String, AlarmRequest>()

    val cancelled = mutableListOf<AlarmRequest>()

    override fun canScheduleExactAlarms(): Boolean = exactAlarmAllowed

    override fun setAlarmClock(request: AlarmRequest) {
        scheduled[request.occurrenceId] = request
    }

    override fun cancel(request: AlarmRequest) {
        cancelled += request
        scheduled.remove(request.occurrenceId)
    }
}
