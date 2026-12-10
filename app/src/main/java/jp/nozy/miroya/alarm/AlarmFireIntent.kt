package jp.nozy.miroya.alarm

import android.content.Context
import android.content.Intent
import java.time.Instant

/** 発火通知の Intent 契約（レシーバーと予約で共有する）。 */
object AlarmFireIntent {
    const val ACTION = "jp.nozy.miroya.action.ALARM_FIRE"

    private const val EXTRA_ALARM_ID = "alarm_id"
    private const val EXTRA_OCCURRENCE_ID = "occurrence_id"
    private const val EXTRA_TRIGGER_AT = "trigger_at"

    fun create(context: Context, request: AlarmRequest): Intent =
        Intent(context, AlarmFireReceiver::class.java)
            .setAction(ACTION)
            .putExtra(EXTRA_ALARM_ID, request.alarmId)
            .putExtra(EXTRA_OCCURRENCE_ID, request.occurrenceId)
            .putExtra(EXTRA_TRIGGER_AT, request.triggerAt.toEpochMilli())

    /** 発火通知として解釈できない Intent なら null。 */
    fun parse(intent: Intent?): ParsedAlarmFire? {
        if (intent == null || intent.action != ACTION) return null
        val alarmId = intent.getStringExtra(EXTRA_ALARM_ID) ?: return null
        val occurrenceId = intent.getStringExtra(EXTRA_OCCURRENCE_ID) ?: return null
        if (!intent.hasExtra(EXTRA_TRIGGER_AT)) return null
        val triggerAtMillis = intent.getLongExtra(EXTRA_TRIGGER_AT, Long.MIN_VALUE)
        if (triggerAtMillis == Long.MIN_VALUE) return null
        return ParsedAlarmFire(
            alarmId = alarmId,
            occurrenceId = occurrenceId,
            triggerAt = Instant.ofEpochMilli(triggerAtMillis),
        )
    }
}

/** 発火通知から読み取った予約情報。 */
data class ParsedAlarmFire(
    val alarmId: String,
    val occurrenceId: String,
    val triggerAt: Instant,
)
