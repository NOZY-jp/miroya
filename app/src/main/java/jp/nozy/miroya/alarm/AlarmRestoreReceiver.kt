package jp.nozy.miroya.alarm

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * 再起動・正確なアラームの許可回復のときに予約を復元する（AC4 / AC6）。
 *
 * `BOOT_COMPLETED` は初回ロック解除後に届く（Direct Boot には対応しない。仕様 §4）。
 */
class AlarmRestoreReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val isRestoreTrigger = action == Intent.ACTION_BOOT_COMPLETED ||
            action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        if (!isRestoreTrigger) return

        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                // 起動・権限回復・画面復帰で同じ入口を使い、プロセス生存中の二重復元を防ぐ。
                val exactGranted = appContext.getSystemService(AlarmManager::class.java)
                    ?.canScheduleExactAlarms() == true
                AlarmRuntime.exactAlarmRecovery(appContext).onResume(exactGranted, Instant.now())
            } finally {
                pending.finish()
            }
        }
    }
}
