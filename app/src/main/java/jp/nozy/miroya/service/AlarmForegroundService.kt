package jp.nozy.miroya.service

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import jp.nozy.miroya.R
import jp.nozy.miroya.alarm.AlarmRuntime
import jp.nozy.miroya.notification.SystemAlarmNotifier

/**
 * 発火中だけ動く前面サービス（仕様 §2・§3・§5.1、AC1 / AC13）。
 *
 * 画面から独立してプロセスを維持し、30 秒ごとの振動を続けられるようにする。
 * 追加の権限要求や電池最適化の除外は行わず、音は出さない（AC5）。
 */
class AlarmForegroundService : Service() {

    private var stateWatcher: AlarmStateChangeWatcher? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        SystemAlarmNotifier(this).ensureChannels()

        // 発火中だけ端末モード・DND・ロック解除の変化を購読する（AC15 / AC2）。
        stateWatcher = AlarmStateChangeWatcher(
            registrar = ContextReceiverRegistrar(this),
            onConditionsChanged = { AlarmRuntime.recheckVibrationConditions(applicationContext) },
            onUserPresent = { AlarmRuntime.refreshOverlay(applicationContext) },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stateWatcher?.start()
        startForeground(NOTIFICATION_ID, buildNotification(this))
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stateWatcher?.stop()
        stateWatcher = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        const val NOTIFICATION_ID = 1

        fun buildNotification(context: Context): Notification = NotificationCompat.Builder(
            context,
            SystemAlarmNotifier.CHANNEL_SERVICE,
        )
            .setSmallIcon(R.drawable.ic_notification_alarm)
            .setContentTitle(context.getString(R.string.service_notification_title))
            .setContentText(context.getString(R.string.service_notification_text))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setSound(null)
            .setVibrate(null)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
    }
}

/** 本番用の [ForegroundServiceController]。 */
class AndroidForegroundServiceController(context: Context) : ForegroundServiceController {

    private val app = context.applicationContext

    override fun start() {
        val intent = Intent(app, AlarmForegroundService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(app, intent)
            } else {
                app.startService(intent)
            }
        } catch (e: RuntimeException) {
            // OS が前面サービスの起動を許さない状況（例: 画面外からの直接起動）。
            // 発火の記録と通知 A は残るので、ここでは落とさない。
        }
    }

    override fun stop() {
        app.stopService(Intent(app, AlarmForegroundService::class.java))
    }
}
