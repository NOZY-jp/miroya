package jp.nozy.miroya.overlay

import jp.nozy.miroya.domain.Alarm
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * オーバーレイ B の表示制御（仕様 §2・§3、AC2 / AC3 / AC8 / AC9 / AC11 / AC12）。
 *
 * 表示可否（許可・ロック・失敗）を判定し、先頭 1 件だけを表示する。停止はその 1 件にだけ作用する。
 */
class OverlayControllerTest {

    private val zone = ZoneId.of("Asia/Tokyo")
    private val window = FakeOverlayWindow()
    private val availability = FakeOverlayAvailability()
    private val stopRequests = mutableListOf<String>()
    private val controller = OverlayController(
        window = window,
        availability = availability,
        onStopRequested = { stopRequests += it },
    )

    private fun alarm(id: String) = Alarm(
        id = "alarm-$id",
        occurrenceId = "occ-$id",
        triggerAt = Instant.parse("2026-12-10T03:00:00Z"),
        timeZone = zone,
        label = "label-$id",
    )

    @Test
    fun showsWhenPermittedAndUnlocked() = runBlocking {
        controller.onActive(alarm("a"))

        assertEquals(listOf("show:occ-a"), window.events)
        assertTrue(window.isShowing)
        assertTrue(controller.canShowOverlay())
    }

    @Test
    fun doesNotShowWithoutOverlayPermission() = runBlocking {
        // AC9: 未許可なら例外にせず、通知 A の経路だけを使う。
        availability.available = false

        controller.onActive(alarm("a"))

        assertTrue(window.events.isEmpty())
        assertFalse(window.isShowing)
        assertFalse(controller.canShowOverlay())
    }

    @Test
    fun doesNotShowWhileScreenIsLocked() = runBlocking {
        // AC2: ロック中は B を出さない（ロック画面用の表示は v0.1 の必須外）。
        availability.available = false

        controller.onActive(alarm("a"))

        assertFalse(window.isShowing)
    }

    @Test
    fun repeatedEventForTheSameAlarmOnlyUpdates() = runBlocking {
        // AC14: 再表示イベントが重なっても窓を積み増さない。
        controller.onActive(alarm("a"))
        controller.onActive(alarm("a"))

        assertEquals(listOf("show:occ-a", "update:occ-a"), window.events)
        assertEquals(1, window.shown.size)
    }

    @Test
    fun promotionSwitchesContentInTheSameWindow() = runBlocking {
        // AC8: 先頭が替わるときも 1 つの窓の中身を入れ替える（閉じて開き直さない）。
        controller.onActive(alarm("a"))
        controller.onActive(alarm("b"))

        assertEquals(listOf("show:occ-a", "update:occ-b"), window.events)
        assertEquals("occ-b", window.current?.occurrenceId)
        assertEquals(1, window.shown.size)
    }

    @Test
    fun hidingAWaitingAlarmKeepsTheActiveOne() = runBlocking {
        // AC8 / AC11: 待機中の 1 件を止めても先頭の B は消さない。
        controller.onActive(alarm("a"))

        controller.hide("occ-b")

        assertEquals("occ-a", window.current?.occurrenceId)
        assertFalse(window.events.contains("hide"))
    }

    @Test
    fun hidingTheActiveAlarmRemovesTheWindow() = runBlocking {
        controller.onActive(alarm("a"))

        controller.hide("occ-a")

        assertNull(window.current)
        assertEquals(listOf("show:occ-a", "hide"), window.events)
    }

    @Test
    fun repeatedHideDoesNotRemoveTwice() = runBlocking {
        controller.onActive(alarm("a"))
        controller.hide("occ-a")
        controller.hide("occ-a")

        assertEquals(1, window.events.count { it == "hide" })
    }

    @Test
    fun stopButtonRequestsStopForTheShownAlarm() = runBlocking {
        // AC3 / AC11: B の「停止」は表示中の 1 件だけを止める要求になる。
        controller.onActive(alarm("a"))

        window.pressStop()

        assertEquals(listOf("occ-a"), stopRequests)
    }

    @Test
    fun showFailureFallsBackWithoutCrash() = runBlocking {
        // AC9 / AC12: addView が失敗しても落とさず、B 経路は使えないものとして扱う。
        window.showResult = false

        controller.onActive(alarm("a"))

        assertFalse(window.isShowing)
        assertFalse(controller.canShowOverlay())
    }

    @Test
    fun retriesAfterAFailureWhenTheNextAlarmFires() = runBlocking {
        window.showResult = false
        controller.onActive(alarm("a"))

        window.showResult = true
        controller.onActive(alarm("b"))

        assertTrue(window.isShowing)
        assertEquals("occ-b", window.current?.occurrenceId)
        assertTrue(controller.canShowOverlay())
    }

    @Test
    fun stopAfterPromotionTargetsTheNewHead() = runBlocking {
        // AC8 / AC11: 先頭が交代したら、B の停止は「いま表示中の 1 件」に作用する。
        controller.onActive(alarm("a"))
        controller.onActive(alarm("b"))

        window.pressStop()

        assertEquals(listOf("occ-b"), stopRequests)
    }

    @Test
    fun stopAfterBeingHiddenDoesNothing() = runBlocking {
        // 窓が無いときの停止操作は何もしない。
        controller.onActive(alarm("a"))
        controller.hide("occ-a")

        window.pressStop()

        assertTrue(stopRequests.isEmpty())
    }

    @Test
    fun hidesWhenPermissionOrUnlockStateIsLost() = runBlocking {
        // AC15 / AC2: 表示できなくなったら黙って取り下げる（通知 A は残る）。
        controller.onActive(alarm("a"))
        availability.available = false

        controller.onActive(alarm("a"))

        assertNull(window.current)
        assertTrue(window.events.contains("hide"))
    }
}
