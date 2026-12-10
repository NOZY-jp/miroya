package jp.nozy.miroya.notification

import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationManagerCompat

/**
 * 通知 A が使えるか（AC9 / AC12）。
 *
 * 通知権限・通知の有効/無効・チャンネルの重要度から判定する。落とさず false を返すだけにする。
 */
class SystemNotificationAvailability(context: Context) {

    private val app = context.applicationContext

    fun isNotificationPathAvailable(): Boolean = try {
        if (!NotificationManagerCompat.from(app).areNotificationsEnabled()) {
            false
        } else {
            val channel = app.getSystemService(NotificationManager::class.java)
                ?.getNotificationChannel(SystemAlarmNotifier.CHANNEL_FIRE)
            channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
        }
    } catch (e: SecurityException) {
        false
    }
}
