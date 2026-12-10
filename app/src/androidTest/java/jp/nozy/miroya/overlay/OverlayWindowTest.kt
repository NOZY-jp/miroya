package jp.nozy.miroya.overlay

import android.Manifest
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.os.ParcelFileDescriptor
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import jp.nozy.miroya.R
import jp.nozy.miroya.domain.Alarm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/**
 * オーバーレイ B の実機（AVD）確認（AC2 / AC3 / AC9）。
 *
 * View の属性と、`WindowManager` への実際の追加・除去を見る。
 */
@RunWith(AndroidJUnit4::class)
class OverlayWindowTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val density = context.resources.displayMetrics.density
    private val alarm = Alarm(
        id = "alarm-1",
        occurrenceId = "occ-1",
        triggerAt = Instant.parse("2026-12-10T03:00:00Z"),
        timeZone = ZoneId.of("Asia/Tokyo"),
        label = "くすり",
    )

    private fun shell(command: String) {
        instrumentation.uiAutomation.executeShellCommand(command).use { descriptor: ParcelFileDescriptor ->
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).readBytes()
        }
    }

    private fun setOverlayPermission(allowed: Boolean) {
        val mode = if (allowed) "allow" else "deny"
        shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW $mode")
    }

    /** ロック画面を解除して、オーバーレイを出せる状態にする（AC2 はロック解除済みが条件）。 */
    private fun unlock() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        val keyguard = context.getSystemService(android.app.KeyguardManager::class.java)
        val deadline = System.currentTimeMillis() + 5_000
        while (keyguard.isKeyguardLocked && System.currentTimeMillis() < deadline) {
            shell("wm dismiss-keyguard")
            Thread.sleep(200)
        }
    }

    @Test
    fun manifestDeclaresOverlayPermissionAndNothingExtra() {
        val requested = context.packageManager
            .getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
            .requestedPermissions
            ?.toList()
            .orEmpty()

        assertTrue(Manifest.permission.SYSTEM_ALERT_WINDOW in requested)
        // 全画面通知・電池最適化の除外は v0.1 では使わない。
        assertTrue(Manifest.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS !in requested)
        assertTrue(Manifest.permission.USE_FULL_SCREEN_INTENT !in requested)
    }

    @Test
    fun overlayViewHasDarkScrimLargeTimeLabelAndTallStopButton() {
        val factory = OverlayViewFactory(context)
        val view = factory.create(alarm) {}

        val background = view.root.background
        assertTrue(background is ColorDrawable)
        assertEquals(OverlayDesign.BACKGROUND_COLOR, (background as ColorDrawable).color)

        val time = view.root.findViewById<TextView>(R.id.overlay_time)
        assertNotNull(time)
        // 表示は端末のタイムゾーンで行う（AC4）。
        assertEquals(OverlayDesign.content(alarm, 400, "アラーム").timeText, time.text.toString())

        val label = view.root.findViewById<TextView>(R.id.overlay_label)
        assertEquals("くすり", label.text.toString())

        val stop = view.root.findViewById<TextView>(R.id.overlay_stop)
        assertEquals(context.getString(R.string.notification_stop), stop.text.toString())
        assertTrue(
            "停止ボタンが 64dp 未満",
            stop.layoutParams.height >= (64 * density).toInt(),
        )

        // 外側タップは窓で吸収し、閉じない。
        assertTrue(view.root.isClickable)
    }

    @Test
    fun overlayWindowDoesNotHideStatusBarAndIgnoresBackKey() {
        val params = WindowManagerOverlayWindow.overlayLayoutParams()

        assertEquals(android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, params.type)
        assertEquals(0, params.flags and android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
        assertEquals(0, params.flags and android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
        // 戻るキーを奪わない（フォーカスを取らない）。
        assertTrue(params.flags and android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
    }

    @Test
    fun timeTextGrowsWithTheWindowWidth() {
        // 画面幅の約 1/3 を保つ（回転しても比率を保つ）。
        val factory = OverlayViewFactory(context)
        val view = factory.create(alarm) {}
        val time = view.root.findViewById<TextView>(R.id.overlay_time)

        val first = time.textSize
        view.root.measure(
            View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY),
        )
        view.root.layout(0, 0, 1200, 2000)
        val second = time.textSize

        assertTrue("幅に応じて時刻が拡大しない ($first -> $second)", second > first)
        assertTrue(
            "拡大後の比率が 1/3 から外れる ($second px)",
            abs(second - 1200 * OverlayDesign.TIME_TEXT_WIDTH_FRACTION) < 30f,
        )
    }

    @Test
    fun stopButtonInvokesTheStopCallback() {
        val factory = OverlayViewFactory(context)
        var stopped = 0
        val view = factory.create(alarm) { stopped += 1 }

        view.root.findViewById<TextView>(R.id.overlay_stop).performClick()

        assertEquals(1, stopped)
    }

    @Test
    fun showsAndHidesThroughWindowManagerWhenPermissionIsGranted() {
        setOverlayPermission(true)
        unlock()
        try {
            assertTrue(
                "オーバーレイ許可が反映されていない",
                android.provider.Settings.canDrawOverlays(context),
            )
            assertTrue(
                "ロック解除済みでも使えない扱いになっている",
                SystemOverlayAvailability(context).isOverlayAvailable(),
            )

            val window = WindowManagerOverlayWindow(context)
            var stopped = 0
            // WindowManager の操作は View 階層を作るのでメインスレッドで行う。
            instrumentation.runOnMainSync {
                assertTrue("addView に失敗した", window.show(alarm) { stopped += 1 })
                assertTrue(window.isShowing)

                window.update(alarm.copy(occurrenceId = "occ-2"))
                assertTrue(window.isShowing)

                window.hide()
                assertFalse(window.isShowing)
            }
            assertEquals(0, stopped)
        } finally {
            setOverlayPermission(false)
        }
    }

    @Test
    fun showFailsWithoutPermissionInsteadOfCrashing() {
        // AC9: 未許可なら表示せず false を返す（通知 A の経路だけを使う）。
        setOverlayPermission(false)
        unlock()
        assertFalse(SystemOverlayAvailability(context).isOverlayAvailable())

        val window = WindowManagerOverlayWindow(context)
        instrumentation.runOnMainSync {
            assertFalse(window.show(alarm) {})
            assertFalse(window.isShowing)
            window.hide()
        }
    }

    @Test
    fun stopAfterPromotionTargetsTheShownAlarm() {
        // AC8 / AC11: 昇格後に実窓の「停止」を押すと、いま表示中の 1 件が停止対象になる。
        setOverlayPermission(true)
        unlock()
        try {
            val stopped = mutableListOf<String>()
            val window = WindowManagerOverlayWindow(context)
            val controller = OverlayController(
                window = window,
                availability = OverlayAvailability { true },
                onStopRequested = { stopped += it },
            )

            kotlinx.coroutines.runBlocking {
                controller.onActive(alarm)
                controller.onActive(alarm.copy(occurrenceId = "occ-b"))
            }

            instrumentation.runOnMainSync {
                window.currentView()?.stopButton?.performClick()
            }

            assertEquals(listOf("occ-b"), stopped)
            kotlinx.coroutines.runBlocking { controller.hide("occ-b") }
            assertFalse(window.isShowing)
        } finally {
            setOverlayPermission(false)
        }
    }

    @Test
    fun showsUpdatesAndHidesFromABackgroundThread() {
        // 受信・復元・停止はバックグラウンドスレッドから来る。窓の操作はメインスレッドで完了させる。
        setOverlayPermission(true)
        unlock()
        try {
            val window = WindowManagerOverlayWindow(context)
            var showResult = false
            var stopped = 0
            val failure = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)

            val worker = Thread {
                try {
                    showResult = window.show(alarm) { stopped += 1 }
                    window.update(alarm.copy(occurrenceId = "occ-2"))
                    window.hide()
                } catch (t: Throwable) {
                    failure.set(t)
                }
            }
            worker.start()
            worker.join(10_000)

            assertNull("バックグラウンドからの操作で例外が起きた: ${failure.get()}", failure.get())
            assertTrue("バックグラウンドからの addView が失敗した", showResult)
            assertFalse(window.isShowing)
            assertEquals(0, stopped)
        } finally {
            setOverlayPermission(false)
        }
    }
}
