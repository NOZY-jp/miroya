package jp.nozy.miroya.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * 発火通知を受け取るレシーバー（AC1 / AC3 / AC10 / AC17）。
 *
 * Intent の `alarm_id` / `occurrence_id` / `trigger_at` を [AlarmFireUseCase] に渡し、DB の最新状態と
 * 一致したときだけ発火させる。通知・オーバーレイ・振動は #5 で [AlarmFireCoordinator] に接続する。
 */
class AlarmFireReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val parsed = AlarmFireIntent.parse(intent) ?: return

        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                AlarmRuntime.fireUseCase(appContext).onAlarmFired(
                    alarmId = parsed.alarmId,
                    occurrenceId = parsed.occurrenceId,
                    triggerAt = parsed.triggerAt,
                    now = Instant.now(),
                )
            } finally {
                pending.finish()
            }
        }
    }
}
