package jp.nozy.miroya.overlay

import android.content.Context
import android.provider.Settings

/**
 * 重ね表示の許可状態（`SYSTEM_ALERT_WINDOW`）を読む。
 *
 * v0.1 では許可要求の導線（#7 の S3）と表示本体（#6）が別 Issue なので、ここでは許可の有無だけを見る。
 */
class SystemOverlayAvailability(context: Context) : OverlayAvailability {

    private val app = context.applicationContext

    override fun isOverlayAvailable(): Boolean = try {
        Settings.canDrawOverlays(app)
    } catch (e: SecurityException) {
        false
    }
}
