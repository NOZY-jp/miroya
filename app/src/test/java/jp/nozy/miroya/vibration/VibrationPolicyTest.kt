package jp.nozy.miroya.vibration

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AC12 / AC15 の判定表: 利用できる経路（A/B）× スイッチ × 端末モード。
 */
class VibrationPolicyTest {

    private val targetBothOn = VibrationTarget("occ", vibrateNotification = true, vibrateOverlay = true)
    private val targetNotificationOnly = VibrationTarget("occ", vibrateNotification = true, vibrateOverlay = false)
    private val targetOverlayOnly = VibrationTarget("occ", vibrateNotification = false, vibrateOverlay = true)
    private val targetBothOff = VibrationTarget("occ", vibrateNotification = false, vibrateOverlay = false)

    private fun availability(
        mode: VibrationMode = VibrationMode.NORMAL,
        hasVibrator: Boolean = true,
        deviceVibrationEnabled: Boolean = true,
        dndAllowsVibration: Boolean = true,
        notificationPath: Boolean = true,
        overlayPath: Boolean = false,
    ) = VibrationAvailability(
        hasVibrator = hasVibrator,
        mode = mode,
        deviceVibrationEnabled = deviceVibrationEnabled,
        dndAllowsVibration = dndAllowsVibration,
        notificationPathAvailable = notificationPath,
        overlayPathAvailable = overlayPath,
    )

    @Test
    fun notificationPathOnlyOn_vibrates() {
        assertTrue(VibrationPolicy.allows(targetNotificationOnly, availability()))
    }

    @Test
    fun overlayPathOnlyOn_vibrates() {
        // 通知が使えない状態でも、オーバーレイが使えてそのスイッチが ON なら振動する。
        assertTrue(
            VibrationPolicy.allows(
                targetOverlayOnly,
                availability(notificationPath = false, overlayPath = true),
            ),
        )
    }

    @Test
    fun bothOn_stillVibrates() {
        assertTrue(VibrationPolicy.allows(targetBothOn, availability(overlayPath = true)))
    }

    @Test
    fun bothOff_doesNotVibrate() {
        assertFalse(VibrationPolicy.allows(targetBothOff, availability(overlayPath = true)))
    }

    @Test
    fun onOnlyForUnavailablePath_doesNotVibrate() {
        // AC12: ON なのが利用できない表示経路だけなら振動しない。
        assertFalse(
            VibrationPolicy.allows(
                targetOverlayOnly,
                availability(notificationPath = true, overlayPath = false),
            ),
        )
        assertFalse(
            VibrationPolicy.allows(
                targetNotificationOnly,
                availability(notificationPath = false, overlayPath = true),
            ),
        )
    }

    @Test
    fun noVibrator_doesNotVibrate() {
        assertFalse(VibrationPolicy.allows(targetBothOn, availability(hasVibrator = false)))
    }

    @Test
    fun normalMode_respectsDeviceVibrationSetting() {
        assertTrue(VibrationPolicy.allows(targetBothOn, availability(mode = VibrationMode.NORMAL)))
        assertFalse(
            VibrationPolicy.allows(
                targetBothOn,
                availability(mode = VibrationMode.NORMAL, deviceVibrationEnabled = false),
            ),
        )
    }

    @Test
    fun vibrateMode_allows() {
        assertTrue(
            VibrationPolicy.allows(
                targetBothOn,
                availability(mode = VibrationMode.VIBRATE, deviceVibrationEnabled = false),
            ),
        )
    }

    @Test
    fun silentMode_followsDeviceVibrationSetting() {
        assertTrue(VibrationPolicy.allows(targetBothOn, availability(mode = VibrationMode.SILENT)))
        assertFalse(
            VibrationPolicy.allows(
                targetBothOn,
                availability(mode = VibrationMode.SILENT, deviceVibrationEnabled = false),
            ),
        )
    }

    @Test
    fun doNotDisturb_followsPolicy() {
        assertTrue(VibrationPolicy.allows(targetBothOn, availability(mode = VibrationMode.DO_NOT_DISTURB)))
        assertFalse(
            VibrationPolicy.allows(
                targetBothOn,
                availability(mode = VibrationMode.DO_NOT_DISTURB, dndAllowsVibration = false),
            ),
        )
    }
}
