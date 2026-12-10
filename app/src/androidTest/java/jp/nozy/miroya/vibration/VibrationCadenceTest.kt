package jp.nozy.miroya.vibration

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs

/**
 * AC13 の実時間確認（画面点灯中）。
 *
 * 本物の Handler スケジューラと単調時計を使い、初回・30 秒・60 秒に 1 パターンずつ再生されることを測る。
 * 消灯中の継続は端末依存のため、この検証では扱わない。
 */
@RunWith(AndroidJUnit4::class)
class VibrationCadenceTest {

    private class RecordingEngine : VibrationEngine {
        val pulseStartMillis = CopyOnWriteArrayList<Long>()
        var cancelCount = 0
            private set

        override fun vibrate(waveform: LongArray) {
            pulseStartMillis += SystemClock.elapsedRealtime()
        }

        override fun cancel() {
            cancelCount += 1
        }
    }

    @Test
    fun pulsesAtStartThirtySecondsAndSixtySeconds() {
        val engine = RecordingEngine()
        val controller = VibrationController(
            engine = engine,
            scheduler = HandlerPulseScheduler(),
            clock = MonotonicClock { SystemClock.elapsedRealtime() },
            availability = VibrationAvailabilitySource {
                VibrationAvailability(
                    hasVibrator = true,
                    mode = VibrationMode.NORMAL,
                    deviceVibrationEnabled = true,
                    dndAllowsVibration = true,
                    notificationPathAvailable = true,
                    overlayPathAvailable = true,
                )
            },
        )

        controller.onActiveChanged(VibrationTarget("occ-1", vibrateNotification = true, vibrateOverlay = true))
        Thread.sleep(62_000)
        controller.onActiveChanged(null)

        val pulses = engine.pulseStartMillis.toList()
        assertEquals("初回・30 秒・60 秒の 3 回だけ再生する", 3, pulses.size)

        val first = pulses[0]
        val second = pulses[1] - first
        val third = pulses[2] - first
        assertTrue("30 秒の再生開始が ±2 秒以内 (実際: $second)", abs(second - 30_000) <= 2_000)
        assertTrue("60 秒の再生開始が ±2 秒以内 (実際: $third)", abs(third - 60_000) <= 2_000)

        // 止めた後に再開しない。
        Thread.sleep(2_000)
        assertEquals(3, engine.pulseStartMillis.size)
    }

    @Test
    fun compressedIntervalStillFollowsTheGrid() {
        // 待ち時間を短くした同じ経路でも、周期の刻みが保たれること（実装の回帰検出用）。
        val engine = RecordingEngine()
        val controller = VibrationController(
            engine = engine,
            scheduler = HandlerPulseScheduler(),
            clock = MonotonicClock { SystemClock.elapsedRealtime() },
            availability = VibrationAvailabilitySource {
                VibrationAvailability(
                    hasVibrator = true,
                    mode = VibrationMode.NORMAL,
                    deviceVibrationEnabled = true,
                    dndAllowsVibration = true,
                    notificationPathAvailable = true,
                    overlayPathAvailable = false,
                )
            },
            intervalMillis = 500,
        )

        controller.onActiveChanged(VibrationTarget("occ-2"))
        Thread.sleep(1_800)
        controller.onActiveChanged(null)

        val pulses = engine.pulseStartMillis.toList()
        assertTrue("500ms 周期で複数回再生する (実際: ${pulses.size})", pulses.size >= 3)
        val gaps = pulses.zipWithNext { a, b -> b - a }
        assertTrue("周期のずれが大きすぎない (実際: $gaps)", gaps.all { abs(it - 500) <= 300 })
    }
}
