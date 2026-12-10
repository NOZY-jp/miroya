package jp.nozy.miroya.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import jp.nozy.miroya.domain.Alarm

/**
 * `WindowManager` に `TYPE_APPLICATION_OVERLAY` の窓を 1 つだけ載せる（仕様 §2、AC2）。
 *
 * - ステータスバーは隠さない（`FLAG_FULLSCREEN` も `FLAG_LAYOUT_IN_SCREEN` も付けない）。
 * - `FLAG_NOT_FOCUSABLE` で戻るキーを奪わない。画面全体を覆うので外側タップは窓が吸収する。
 * - `addView` が失敗したら false を返し、呼び出し側は通知 A の経路へ退避する（AC9）。
 */
class WindowManagerOverlayWindow(
    context: Context,
    private val factory: OverlayViewFactory = OverlayViewFactory(context),
    private val windowManager: WindowManager? =
        context.applicationContext.getSystemService(WindowManager::class.java),
) : OverlayWindow {

    private var view: OverlayView? = null

    override val isShowing: Boolean
        get() = view != null

    override fun show(alarm: Alarm, onStop: () -> Unit): Boolean {
        val manager = windowManager ?: return false
        if (view != null) {
            update(alarm)
            return true
        }

        return try {
            val created = factory.create(alarm, onStop)
            manager.addView(created.root, overlayLayoutParams())
            view = created
            true
        } catch (e: RuntimeException) {
            // BadTokenException / InvalidDisplayException / SecurityException など。
            view = null
            false
        }
    }

    override fun update(alarm: Alarm) {
        view?.bind(alarm)
    }

    override fun hide() {
        val current = view ?: return
        view = null
        windowManager?.let { manager -> runCatching { manager.removeView(current.root) } }
    }

    companion object {
        /** オーバーレイ窓の属性。ステータスバーを隠さず、戻るキーも奪わない。 */
        fun overlayLayoutParams(): WindowManager.LayoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            title = "miroya-alarm-overlay"
        }
    }
}
