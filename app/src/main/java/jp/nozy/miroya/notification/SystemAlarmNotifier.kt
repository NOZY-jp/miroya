package jp.nozy.miroya.notification

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import jp.nozy.miroya.MainActivity
import jp.nozy.miroya.R
import jp.nozy.miroya.domain.Alarm
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 通知 A（通常通知）の実装（仕様 §2、AC1 / AC5 / AC11）。
 *
 * - チャンネルは無音・自動振動なし。振動は [jp.nozy.miroya.vibration.VibrationController] が一元管理する。
 * - 1 回分の予約（`occurrence_id`）ごとに 1 件。通知 ID は `occurrence_id` から作るので、同じ予約の再投稿は置き換わる。
 * - 「停止」は [AlarmStopReceiver] 宛ての明示的な `PendingIntent`。
 */
class SystemAlarmNotifier(context: Context) : AlarmNotifier {

    private val app = context.applicationContext
    private val manager = NotificationManagerCompat.from(app)

    /** チャンネルを作る（既にあれば何もしない）。テストからも呼ぶ。 */
    fun ensureChannels() {
        val system = app.getSystemService(NotificationManager::class.java) ?: return

        val fire = NotificationChannel(
            CHANNEL_FIRE,
            app.getString(R.string.notification_channel_fire),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = app.getString(R.string.notification_channel_fire_description)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val service = NotificationChannel(
            CHANNEL_SERVICE,
            app.getString(R.string.notification_channel_service),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = app.getString(R.string.notification_channel_service_description)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }

        system.createNotificationChannels(listOf(fire, service))
    }

    override suspend fun post(alarm: Alarm) {
        ensureChannels()
        // 権限が無い・チャンネルが無効な場合でも落とさない（AC9）。投稿は OS が抑止する。
        if (!hasPostNotificationPermission()) return
        try {
            manager.notify(notificationIdFor(alarm.occurrenceId), build(alarm))
        } catch (e: SecurityException) {
            // 権限が取り消された直後など。発火の記録と振動は続ける。
        }
    }

    private fun hasPostNotificationPermission(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    override suspend fun cancel(occurrenceId: String) {
        manager.cancel(notificationIdFor(occurrenceId))
    }

    private fun build(alarm: Alarm): Notification {
        val stopAction = NotificationCompat.Action.Builder(
            0,
            app.getString(R.string.notification_stop),
            AlarmStopIntent.create(app, alarm.occurrenceId),
        ).build()

        return NotificationCompat.Builder(app, CHANNEL_FIRE)
            .setSmallIcon(R.drawable.ic_notification_alarm)
            .setContentTitle(alarm.label.ifBlank { app.getString(R.string.notification_default_label) })
            .setContentText(timeText(alarm))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setWhen(alarm.triggerAt.toEpochMilli())
            .setShowWhen(true)
            .setSilent(true)
            .setSound(null)
            .setVibrate(null)
            .setDefaults(0)
            .setAutoCancel(false)
            .setContentIntent(openAppIntent())
            .addAction(stopAction)
            .build()
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        app,
        0,
        Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun timeText(alarm: Alarm): String =
        TIME_FORMAT.format(alarm.triggerAt.atZone(ZoneId.systemDefault()))

    companion object {
        /** 発火中のアラームの通知 A。 */
        const val CHANNEL_FIRE = "alarm_fire"

        /** 発火中だけ動く前面サービスの状態通知。 */
        const val CHANNEL_SERVICE = "alarm_service"

        private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm")

        /** 予約ごとの通知 ID。前面サービスの通知（1）とぶつからない範囲にする。 */
        fun notificationIdFor(occurrenceId: String): Int =
            (occurrenceId.hashCode() and 0x0FFFFFFF) + 100
    }
}
