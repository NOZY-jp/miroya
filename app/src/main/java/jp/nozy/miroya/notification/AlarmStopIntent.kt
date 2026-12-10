package jp.nozy.miroya.notification

import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * 通知 A の「停止」から [AlarmStopReceiver] を指す `PendingIntent` の契約。
 *
 * 対象は `occurrence_id` で指定する。要求コードも `occurrence_id` から作るので、同じ予約の停止は同じ PendingIntent になる。
 */
object AlarmStopIntent {

    const val ACTION = "jp.nozy.miroya.action.ALARM_STOP"

    private const val EXTRA_OCCURRENCE_ID = "occurrence_id"

    fun create(context: Context, occurrenceId: String): PendingIntent = PendingIntent.getBroadcast(
        context.applicationContext,
        requestCode(occurrenceId),
        Intent(context.applicationContext, AlarmStopReceiver::class.java)
            .setAction(ACTION)
            .putExtra(EXTRA_OCCURRENCE_ID, occurrenceId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** 停止要求の対象。停止要求でなければ null。 */
    fun parse(intent: Intent?): String? {
        if (intent == null || intent.action != ACTION) return null
        return intent.getStringExtra(EXTRA_OCCURRENCE_ID)
    }

    private fun requestCode(occurrenceId: String): Int = occurrenceId.hashCode() and 0x7FFFFFFF
}
