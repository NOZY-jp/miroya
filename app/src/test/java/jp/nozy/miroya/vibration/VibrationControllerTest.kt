package jp.nozy.miroya.vibration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 単一振動コントローラ（§5.1 / §5.2、AC13 / AC14 / AC15）。
 *
 * 時計とスケジューラを手動で進め、1 パターン（1 秒）を 30 秒ごとに 1 回だけ再生することを固定する。
 */
class VibrationControllerTest {

    private val clock = FakeClock()
    private val scheduler = ManualPulseScheduler(clock)
    private val engine = FakeVibrationEngine(clock)
    private val availability = MutableAvailability()

    private val controller = VibrationController(
        engine = engine,
        scheduler = scheduler,
        clock = clock,
        availability = availability,
    )

    private val target = VibrationTarget("occ-1", vibrateNotification = true, vibrateOverlay = true)

    @Test
    fun firstTargetPulsesImmediatelyWithFixedWaveform() {
        controller.onActiveChanged(target)

        assertEquals(listOf(0L), engine.pulses)
        assertEquals(listOf(VibrationPattern.waveform.toList()), engine.waveforms)
        assertTrue(controller.isPulsing)
    }

    @Test
    fun pulsesAtThirtyAndSixtySecondsUntilStopped() {
        controller.onActiveChanged(target)

        scheduler.advanceTo(30_000)
        scheduler.advanceTo(60_000)

        assertEquals(listOf(0L, 30_000L, 60_000L), engine.pulses)
    }

    @Test
    fun repeatedEventForSameTargetDoesNotDoublePulse() {
        // AC14: 発火通知の重複や B の再表示が重なっても二重再生しない。
        controller.onActiveChanged(target)
        controller.onActiveChanged(target)
        controller.onActiveChanged(target.copy(vibrateOverlay = false))

        assertEquals(1, engine.pulses.size)

        scheduler.advanceTo(30_000)
        controller.onActiveChanged(target)
        assertEquals(2, engine.pulses.size)
    }

    @Test
    fun outOfOrderHeadInsertionKeepsOnePulseForTheBatch() {
        // AC8 / AC14: 同じ発火バッチで後から先頭が届いても、再生中のパターンは再開しない。
        controller.onActiveChanged(target)
        val earlier = VibrationTarget("occ-0", vibrateNotification = true, vibrateOverlay = true)

        controller.onActiveInserted(earlier)

        assertEquals(1, engine.pulses.size)
        assertEquals(0, engine.cancelCount)
        assertEquals("occ-0", controller.activeTarget?.occurrenceId)

        scheduler.advanceTo(30_000)
        assertEquals(2, engine.pulses.size)
    }

    @Test
    fun earlierHeadWithVibrationOffStopsTheRunningPulse() {
        controller.onActiveChanged(target)
        val earlierOff = VibrationTarget("occ-0", vibrateNotification = false, vibrateOverlay = false)

        controller.onActiveInserted(earlierOff)

        assertEquals(1, engine.cancelCount)
        assertEquals(1, engine.pulses.size)
        scheduler.advanceTo(60_000)
        assertEquals(1, engine.pulses.size)
    }

    @Test
    fun earlierHeadStartsPulseWhenPreviousHeadWasSilent() {
        controller.onActiveChanged(target.copy(vibrateNotification = false, vibrateOverlay = false))
        assertTrue(engine.pulses.isEmpty())
        val earlierOn = VibrationTarget("occ-0", vibrateNotification = true, vibrateOverlay = true)

        controller.onActiveInserted(earlierOn)

        assertEquals(1, engine.pulses.size)
        assertEquals("occ-0", controller.activeTarget?.occurrenceId)
    }

    @Test
    fun bothRoutesOnStillPlaysOnePatternPerCycle() {
        availability.notificationPathAvailable = true
        availability.overlayPathAvailable = true

        controller.onActiveChanged(target)
        scheduler.advanceTo(30_000)

        assertEquals(2, engine.pulses.size)
        assertEquals(2, engine.waveforms.size)
    }

    @Test
    fun onOnlyForUnavailableRouteDoesNotVibrate() {
        // AC12: 通知は使えるがスイッチ OFF、オーバーレイは ON だが使えない。
        availability.notificationPathAvailable = true
        availability.overlayPathAvailable = false

        controller.onActiveChanged(target.copy(vibrateNotification = false, vibrateOverlay = true))
        scheduler.advanceTo(60_000)

        assertTrue(engine.pulses.isEmpty())
        assertFalse(controller.isPulsing)
    }

    @Test
    fun bothSwitchesOffDoesNotVibrate() {
        availability.overlayPathAvailable = true

        controller.onActiveChanged(target.copy(vibrateNotification = false, vibrateOverlay = false))
        scheduler.advanceTo(60_000)

        assertTrue(engine.pulses.isEmpty())
    }

    @Test
    fun silentModeWithVibrationDisabledDoesNotVibrate() {
        availability.mode = VibrationMode.SILENT
        availability.deviceVibrationEnabled = false

        controller.onActiveChanged(target)
        scheduler.advanceTo(60_000)

        assertTrue(engine.pulses.isEmpty())
    }

    @Test
    fun switchingToSuppressingModeCancelsRunningPulseImmediately() {
        // AC15: 再生中に振動を抑える設定へ移ったら、現在の振動も打ち切る。
        controller.onActiveChanged(target)
        clock.nowMillis = 300
        assertTrue(controller.isPulsing)

        availability.mode = VibrationMode.DO_NOT_DISTURB
        availability.dndAllowsVibration = false
        controller.onConditionsChanged()

        assertEquals(1, engine.cancelCount)
        assertFalse(engine.isRunning)
        assertFalse(controller.isPulsing)

        scheduler.advanceTo(90_000)
        assertEquals(1, engine.pulses.size)
    }

    @Test
    fun stopCancelsPulseAndTimerAndNeverResumes() {
        // AC3 / AC15: 停止で即時中断し、その後 60 秒観察しても再開しない。
        controller.onActiveChanged(target)
        clock.nowMillis = 300

        controller.onActiveChanged(null)

        assertEquals(1, engine.cancelCount)
        assertNull(controller.activeTarget)
        assertEquals(0, scheduler.pendingCount())

        scheduler.advanceTo(60_000)
        controller.onConditionsChanged()
        scheduler.advanceTo(120_000)

        assertEquals(1, engine.pulses.size)
    }

    @Test
    fun promotionPulsesImmediatelyAndRestartsCycle() {
        // AC8: 先頭を止めると次の 1 件へ昇格し、その時点で初回の 1 回を再生する。
        controller.onActiveChanged(target)
        scheduler.advanceTo(40_000)
        assertEquals(2, engine.pulses.size)

        val next = VibrationTarget("occ-2", vibrateNotification = true, vibrateOverlay = true)
        controller.onActiveChanged(next)

        assertEquals(listOf(0L, 30_000L, 40_000L), engine.pulses)
        assertEquals("occ-2", controller.activeTarget?.occurrenceId)
        assertEquals(30_000L, scheduler.pendingDelayMillis())

        scheduler.advanceTo(70_000)
        assertEquals(listOf(0L, 30_000L, 40_000L, 70_000L), engine.pulses)
    }

    @Test
    fun lateTickPulsesOnceAndKeepsTheGrid() {
        // AC13: 遅れて実行された周期の分を連続で再生しない。
        controller.onActiveChanged(target)
        scheduler.jumpTo(45_000)
        scheduler.runDue()

        assertEquals(listOf(0L, 45_000L), engine.pulses)
        assertEquals(15_000L, scheduler.pendingDelayMillis())
    }

    @Test
    fun missedCyclesAreSkippedInsteadOfBursting() {
        controller.onActiveChanged(target)
        scheduler.jumpTo(95_000)
        scheduler.runDue()

        assertEquals(listOf(0L, 95_000L), engine.pulses)
        assertEquals(25_000L, scheduler.pendingDelayMillis())

        scheduler.advanceTo(120_000)
        assertEquals(listOf(0L, 95_000L, 120_000L), engine.pulses)
    }

    @Test
    fun conditionsChangeWhileAllowedDoesNotAddExtraPulse() {
        controller.onActiveChanged(target)
        clock.nowMillis = 300

        controller.onConditionsChanged()

        assertEquals(1, engine.pulses.size)
        assertEquals(0, engine.cancelCount)
    }
}
