package jp.nozy.miroya.vibration

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** §5.1 の 1 パターン（1 秒）と 30 秒周期を固定する。 */
class VibrationPatternTest {

    @Test
    fun waveformIsOneSecondOfThreePulses() {
        // 150ms 振動 → 150ms 休み → 150ms 振動 → 150ms 休み → 400ms 振動
        assertArrayEquals(
            longArrayOf(0, 150, 150, 150, 150, 400),
            VibrationPattern.waveform,
        )
    }

    @Test
    fun patternLastsOneSecond() {
        val offOn = VibrationPattern.waveform.drop(1)
        assertEquals(1_000L, offOn.sum())
        assertEquals(VibrationPattern.TOTAL_MILLIS, offOn.sum())
    }

    @Test
    fun repeatIntervalIsThirtySeconds() {
        assertEquals(30_000L, VibrationPattern.INTERVAL_MILLIS)
        assertTrue(VibrationPattern.INTERVAL_MILLIS > VibrationPattern.TOTAL_MILLIS)
    }
}
