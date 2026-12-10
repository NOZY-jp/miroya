package jp.nozy.miroya.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import androidx.annotation.VisibleForTesting
import jp.nozy.miroya.domain.Alarm
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * `WindowManager` に `TYPE_APPLICATION_OVERLAY` の窓を 1 つだけ載せる（仕様 §2、AC2）。
 *
 * - ステータスバーは隠さない（`FLAG_FULLSCREEN` も `FLAG_LAYOUT_IN_SCREEN` も付けない）。
 * - `FLAG_NOT_FOCUSABLE` で戻るキーを奪わない。画面全体を覆うので外側タップは窓が吸収する。
 * - `addView` が失敗したら false を返し、呼び出し側は通知 A の経路へ退避する（AC9）。
 * - 窓と View の操作は**必ずメインスレッド**で行う。呼び出し元はバックグラウンドスレッド
 *   （アラーム受信・復元・停止）なので、メインスレッドへ渡して完了まで待ち、成否を返す。
 */
class WindowManagerOverlayWindow(
    context: Context,
    private val factory: OverlayViewFactory = OverlayViewFactory(context),
    private val windowManager: WindowManager? =
        context.applicationContext.getSystemService(WindowManager::class.java),
) : OverlayWindow {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var view: OverlayView? = null

    override val isShowing: Boolean
        get() = view != null

    override fun show(alarm: Alarm, onStop: () -> Unit): Boolean = onMainThread {
        val manager = windowManager ?: return@onMainThread false
        if (view != null) {
            view?.bind(alarm)
            return@onMainThread true
        }

        try {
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
        onMainThread {
            view?.bind(alarm)
            true
        }
    }

    override fun hide() {
        onMainThread {
            val current = view
            view = null
            if (current != null) {
                windowManager?.let { manager -> runCatching { manager.removeView(current.root) } }
            }
            true
        }
    }

    /** テスト用。表示中の View（表示していなければ null）。 */
    @VisibleForTesting
    fun currentView(): OverlayView? = view

    /**
     * メインスレッドで実行する。
     *
     * すでにメインスレッドなら同期実行し、それ以外はメインスレッドへ渡して完了を待つ。
     * 呼び出し元へ例外を漏らさない（落とさず false / 何もしない）。
     */
    private fun onMainThread(block: () -> Boolean): Boolean {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return runCatching(block).getOrDefault(false)
        }

        val latch = CountDownLatch(1)
        var result = false
        val posted = mainHandler.post {
            try {
                result = block()
            } catch (e: RuntimeException) {
                result = false
            } finally {
                latch.countDown()
            }
        }
        if (!posted) return false

        return try {
            if (latch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)) result else false
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }

    companion object {
        private const val TIMEOUT_MS = 5_000L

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
