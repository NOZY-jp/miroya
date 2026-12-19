package jp.nozy.miroya.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat

/** 動的レシーバーの登録。解除できることだけを表す。 */
fun interface WatcherRegistration {
    fun cancel()
}

/** ブロードキャスト購読の境界。テストでは登録内容と受信を記録する実装に差し替える。 */
fun interface ReceiverRegistrar {
    fun register(actions: List<String>, onReceive: (String?) -> Unit): WatcherRegistration
}

/**
 * 発火中に端末の状態変化を購読する（仕様 §5.2、AC15 / AC2）。
 *
 * - 端末モード（通常・バイブのみ・サイレント）の変化と DND の変化で、振動の可否を再判定する。
 *   再生中の振動は [jp.nozy.miroya.vibration.VibrationController] が即時に打ち切る。
 * - ロック解除（`USER_PRESENT`）で、出せるようになったオーバーレイ B を表示し直す。
 *
 * 30 秒周期の再生とは独立で、`AlarmManager` は使わない。
 */
class AlarmStateChangeWatcher(
    private val registrar: ReceiverRegistrar,
    private val onConditionsChanged: () -> Unit,
    private val onUserPresent: () -> Unit = {},
    private val actions: List<String> = DEFAULT_ACTIONS,
) {

    private var registration: WatcherRegistration? = null

    fun start() {
        if (registration != null) return
        registration = registrar.register(actions, ::dispatch)
    }

    fun stop() {
        registration?.cancel()
        registration = null
    }

    @VisibleForTesting
    internal fun dispatch(action: String?) {
        if (registration == null) return
        when (action) {
            ACTION_USER_PRESENT -> onUserPresent()
            else -> if (action != null && action in actions) onConditionsChanged()
        }
    }

    companion object {
        const val ACTION_RINGER_MODE_CHANGED = "android.media.RINGER_MODE_CHANGED"
        const val ACTION_INTERRUPTION_FILTER_CHANGED = "android.app.action.INTERRUPTION_FILTER_CHANGED"
        const val ACTION_USER_PRESENT = "android.intent.action.USER_PRESENT"

        val DEFAULT_ACTIONS: List<String> = listOf(
            ACTION_RINGER_MODE_CHANGED,
            ACTION_INTERRUPTION_FILTER_CHANGED,
            ACTION_USER_PRESENT,
        )
    }
}

/**
 * `Context` に動的レシーバーを登録する本番実装。
 *
 * 端末モードや DND の変化は保護ブロードキャストなので、エクスポートしないレシーバーで受ける。
 */
class ContextReceiverRegistrar(
    context: Context,
    private val actions: List<String>? = null,
) : ReceiverRegistrar {

    private val app = context.applicationContext

    override fun register(actions: List<String>, onReceive: (String?) -> Unit): WatcherRegistration {
        val target = this.actions ?: actions
        val filter = IntentFilter().apply { target.forEach(::addAction) }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                onReceive(intent?.action)
            }
        }

        // USER_PRESENT は SystemUI（別アプリ UID）から届くため、NOT_EXPORTED では受信できない。
        // 対象は保護されたシステムブロードキャストだけなので EXPORTED で登録する（Android 14）。
        ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_EXPORTED)

        return WatcherRegistration { runCatching { app.unregisterReceiver(receiver) } }
    }
}
