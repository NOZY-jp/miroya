package jp.nozy.miroya.overlay

import android.app.KeyguardManager
import android.content.Context
import android.provider.Settings

/**
 * 重ね表示が使えるかを読む（AC2 / AC9）。
 *
 * 許可（`SYSTEM_ALERT_WINDOW`）だけでなく、ロック解除済みであることも条件にする。
 * ロック中は B を出さず、通知 A の経路だけを使う（ロック中のオーバーレイは v0.1 の必須外）。
 */
class SystemOverlayAvailability(context: Context) : OverlayAvailability {

    private val app = context.applicationContext
    private val keyguardManager: KeyguardManager? = app.getSystemService(KeyguardManager::class.java)

    override fun isOverlayAvailable(): Boolean = try {
        Settings.canDrawOverlays(app) && keyguardManager?.isKeyguardLocked != true
    } catch (e: SecurityException) {
        false
    }
}
