package jp.nozy.miroya.ui.permission

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import jp.nozy.miroya.notification.SystemAlarmNotifier
import jp.nozy.miroya.ui.model.PermissionStatus
import android.app.NotificationManager

/** 権限と通知チャンネルの状態を読む境界（テストでは固定値を返す実装に差し替える）。 */
fun interface PermissionStatusSource {
    suspend fun read(): PermissionStatus
}

/**
 * 端末の実際の状態を読む（仕様 §6、AC6）。
 *
 * 初回表示・復帰・設定画面から戻ったときに読み直し、使えない経路を一覧のバナーへ反映する。
 */
class AndroidPermissionStatusSource(context: Context) : PermissionStatusSource {

    private val app = context.applicationContext

    override suspend fun read(): PermissionStatus = PermissionStatus(
        notificationsGranted = notificationsGranted(),
        notificationChannelEnabled = channelEnabled(),
        exactAlarmGranted = exactAlarmGranted(),
        overlayGranted = Settings.canDrawOverlays(app),
    )

    private fun notificationsGranted(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /** チャンネルがまだ作られていない（= 初回起動前）ときは有効として扱う。 */
    private fun channelEnabled(): Boolean {
        val manager = app.getSystemService(NotificationManager::class.java) ?: return true
        val channel = manager.getNotificationChannel(SystemAlarmNotifier.CHANNEL_FIRE) ?: return true
        return channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    private fun exactAlarmGranted(): Boolean {
        val manager = app.getSystemService(AlarmManager::class.java) ?: return false
        return manager.canScheduleExactAlarms()
    }
}
