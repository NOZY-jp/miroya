package jp.nozy.miroya.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import jp.nozy.miroya.alarm.AlarmRuntime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * 通知 A の「停止」を受けるレシーバー（§2・§3、AC3 / AC11）。
 *
 * 停止は 1 回分の予約（`occurrence_id`）にだけ作用し、[AlarmRuntime.stopUseCase] で
 * 状態遷移・通知の取消・振動の停止・前面サービスの終了まで同じ処理を通す。
 */
class AlarmStopReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val occurrenceId = AlarmStopIntent.parse(intent) ?: return

        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                AlarmRuntime.stopUseCase(appContext).stop(occurrenceId, Instant.now())
            } finally {
                pending.finish()
            }
        }
    }
}
