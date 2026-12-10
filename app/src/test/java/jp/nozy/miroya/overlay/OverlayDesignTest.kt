package jp.nozy.miroya.overlay

import jp.nozy.miroya.domain.Alarm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * オーバーレイ B の見た目の規則（仕様 §2、AC2）。
 *
 * 実際の View を作る前に、暗色半透明・時刻の大きさ（画面幅の約 1/3）・停止ボタン 64dp 以上・
 * ステータスバーを隠さないこと・戻るや外側タップで閉じないことを決めておく。
 */
class OverlayDesignTest {

    private val zone = ZoneId.of("Asia/Tokyo")
    private val alarm = Alarm(
        id = "alarm-1",
        occurrenceId = "occ-1",
        triggerAt = Instant.parse("2026-12-10T03:00:00Z"),
        timeZone = zone,
        label = "くすり",
    )

    private fun content(screenWidthDp: Int = 411) = OverlayDesign.content(
        alarm = alarm,
        screenWidthDp = screenWidthDp,
        fallbackLabel = "アラーム",
        zone = zone,
    )

    @Test
    fun timeTextIsTheTriggerTime() {
        assertEquals("12:00", content().timeText)
    }

    @Test
    fun timeTextIsAboutOneThirdOfTheScreenWidth() {
        listOf(320, 411, 480).forEach { width ->
            val size = content(width).timeTextSizeSp
            assertTrue(
                "画面幅 ${width}dp に対して時刻が大きすぎる/小さすぎる: $size",
                size in (width / 3f - 8f)..(width / 3f + 8f),
            )
        }
    }

    @Test
    fun backgroundIsDarkAndSemiTransparent() {
        val color = content().backgroundColor
        val alpha = (color ushr 24) and 0xFF
        assertTrue("半透明であること (alpha=$alpha)", alpha in 0x80..0xF0)

        val red = (color ushr 16) and 0xFF
        val green = (color ushr 8) and 0xFF
        val blue = color and 0xFF
        val luminance = (0.2126 * red + 0.7152 * green + 0.0722 * blue) / 255.0
        assertTrue("暗色であること (luminance=$luminance)", luminance < 0.2)
    }

    @Test
    fun stopButtonIsTallEnoughToTap() {
        assertTrue(content().stopButtonHeightDp >= 64)
    }

    @Test
    fun statusBarStaysVisible() {
        assertFalse(content().hidesStatusBar)
    }

    @Test
    fun backAndOutsideTapDoNotDismiss() {
        val content = content()
        assertFalse(content.dismissOnBack)
        assertFalse(content.dismissOnOutsideTouch)
    }

    @Test
    fun blankLabelFallsBackToDefault() {
        val noLabel = alarm.copy(label = "")
        val content = OverlayDesign.content(noLabel, 411, "アラーム", zone)
        assertEquals("アラーム", content.label)
    }
}
