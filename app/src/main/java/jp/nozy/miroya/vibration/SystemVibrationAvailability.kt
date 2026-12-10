package jp.nozy.miroya.vibration

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import jp.nozy.miroya.notification.SystemNotificationAvailability
import jp.nozy.miroya.overlay.OverlayAvailability
import jp.nozy.miroya.overlay.SystemOverlayAvailability

/**
 * 端末のモード・振動設定・経路の可否をまとめて読み出す（仕様 §5.2）。
 *
 * 判定そのものは [VibrationPolicy] が持つ。ここは Android の値を集めるだけ。
 */
class SystemVibrationAvailability(
    context: Context,
    private val overlayAvailability: OverlayAvailability = SystemOverlayAvailability(context),
) : VibrationAvailabilitySource {

    private val app = context.applicationContext
    private val vibrator: Vibrator? = app.getSystemService(VibratorManager::class.java)?.defaultVibrator
    private val audioManager: AudioManager? = app.getSystemService(AudioManager::class.java)
    private val notificationManager: NotificationManager? =
        app.getSystemService(NotificationManager::class.java)
    private val notificationAvailability = SystemNotificationAvailability(app)

    override fun current(): VibrationAvailability = VibrationAvailability(
        hasVibrator = vibrator?.hasVibrator() == true,
        mode = currentMode(),
        deviceVibrationEnabled = deviceVibrationEnabled(),
        dndAllowsVibration = dndAllowsVibration(),
        notificationPathAvailable = notificationAvailability.isNotificationPathAvailable(),
        overlayPathAvailable = overlayAvailability.isOverlayAvailable(),
    )

    private fun currentMode(): VibrationMode {
        val filter = notificationManager?.currentInterruptionFilter
            ?: NotificationManager.INTERRUPTION_FILTER_ALL
        if (filter != NotificationManager.INTERRUPTION_FILTER_ALL) return VibrationMode.DO_NOT_DISTURB

        return when (audioManager?.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> VibrationMode.SILENT
            AudioManager.RINGER_MODE_VIBRATE -> VibrationMode.VIBRATE
            else -> VibrationMode.NORMAL
        }
    }

    private fun deviceVibrationEnabled(): Boolean = try {
        Settings.System.getInt(app.contentResolver, Settings.System.VIBRATE_ON, 1) != 0
    } catch (e: SecurityException) {
        true
    }

    /**
     * DND の設定が振動を許可しているか。
     *
     * アラームだけ許可する設定（`INTERRUPTION_FILTER_ALARMS`）と、優先カテゴリにアラームを含む設定を許可とみなす。
     * 例外の要求や設定の書き換えは行わない。
     */
    private fun dndAllowsVibration(): Boolean = try {
        val manager = notificationManager ?: return true
        when (manager.currentInterruptionFilter) {
            NotificationManager.INTERRUPTION_FILTER_ALL -> true
            NotificationManager.INTERRUPTION_FILTER_ALARMS -> true
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> {
                val categories = manager.notificationPolicy?.priorityCategories ?: return true
                categories and NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS != 0
            }

            else -> false
        }
    } catch (e: SecurityException) {
        true
    }
}
