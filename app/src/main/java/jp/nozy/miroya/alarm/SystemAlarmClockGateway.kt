package jp.nozy.miroya.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import jp.nozy.miroya.MainActivity

/**
 * [AlarmClockGateway] の実装。`AlarmManager.setAlarmClock` で正確なアラームを登録する。
 *
 * `PendingIntent` の同一性は「要求コード（`occurrence_id` から作る）＋ action ＋ component」で決まるため、
 * 同じ `occurrence_id` の登録は置き換わり、取消は同じ `occurrence_id` で確実に一致する。
 */
class SystemAlarmClockGateway(private val context: Context) : AlarmClockGateway {

    private val alarmManager: AlarmManager =
        context.getSystemService(AlarmManager::class.java)

    override fun canScheduleExactAlarms(): Boolean = alarmManager.canScheduleExactAlarms()

    override fun setAlarmClock(request: AlarmRequest) {
        val info = AlarmManager.AlarmClockInfo(
            request.triggerAt.toEpochMilli(),
            showIntent(request),
        )
        alarmManager.setAlarmClock(info, fireIntent(request))
    }

    override fun cancel(request: AlarmRequest) {
        alarmManager.cancel(fireIntent(request))
    }

    private fun fireIntent(request: AlarmRequest): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode(request),
            AlarmFireIntent.create(context, request),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun showIntent(request: AlarmRequest): PendingIntent =
        PendingIntent.getActivity(
            context,
            requestCode(request),
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    companion object {
        /** `occurrence_id` ごとに一意な要求コード。 */
        fun requestCode(request: AlarmRequest): Int = request.occurrenceId.hashCode() and 0x7FFFFFFF
    }
}
