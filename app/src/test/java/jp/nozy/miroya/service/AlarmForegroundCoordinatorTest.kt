package jp.nozy.miroya.service

import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.domain.InMemoryAlarmStorage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * 発火コーディネーター（§2・§3・§4、AC1 / AC8 / AC11）。
 *
 * 通知 A は発火した全件に出す。オーバーレイ B と振動は先頭 1 件だけに向ける。
 */
class AlarmForegroundCoordinatorTest {

    private val zone = ZoneId.of("Asia/Tokyo")
    private val now = Instant.parse("2026-12-10T00:00:00Z")
    private lateinit var repository: AlarmRepository
    private lateinit var harness: AlarmPresentationHarness

    @Before
    fun setUp() = runBlocking {
        repository = AlarmRepository.create(InMemoryAlarmStorage())
        harness = AlarmPresentationHarness(repository)
    }

    private fun alarm(id: String, triggerOffsetSeconds: Long = 0): Alarm = Alarm(
        id = "alarm-$id",
        occurrenceId = "occ-$id",
        triggerAt = now.plusSeconds(triggerOffsetSeconds),
        timeZone = zone,
        label = "label-$id",
    )

    /** 保存して発火させ、コーディネーターへ引き渡す（#4 の経路と同じ）。 */
    private suspend fun fire(alarm: Alarm): Alarm {
        repository.save(alarm, now)
        repository.fire(alarm.occurrenceId, alarm.triggerAt, now)
        harness.coordinator.onFired(alarm)
        return alarm
    }

    @Test
    fun firedAlarmPostsItsOwnNotificationAndStartsFiringService() = runBlocking {
        val a = fire(alarm("a"))

        assertEquals(listOf(a), harness.notifier.posted)
        assertEquals(1, harness.service.starts)
        assertEquals(a.occurrenceId, harness.coordinator.active?.occurrenceId)
    }

    @Test
    fun firstFiredAlarmBecomesActiveWithOverlayAndVibration() = runBlocking {
        val a = fire(alarm("a"))

        assertEquals(listOf(a), harness.overlay.shown)
        assertEquals(1, harness.engine.pulses.size)
        assertEquals("occ-a", harness.vibration.activeTarget?.occurrenceId)
    }

    @Test
    fun secondFiredAlarmPostsNotificationButKeepsFirstActive() = runBlocking {
        // AC8: 2 件とも発火を記録し、それぞれの通知 A を出す。B と振動は先頭 1 件のみ。
        fire(alarm("a"))
        fire(alarm("b", triggerOffsetSeconds = 1))

        assertEquals(listOf("occ-a", "occ-b"), harness.notifier.posted.map { it.occurrenceId })
        assertEquals(listOf("occ-a"), harness.overlay.shown.map { it.occurrenceId })
        assertEquals(1, harness.engine.pulses.size)
        assertEquals("occ-a", harness.coordinator.active?.occurrenceId)
    }

    @Test
    fun simultaneousFiresArrivingOutOfOrderKeepOnePulseForTheHead() = runBlocking {
        // 実機では同時刻の 2 件のうち登録順が後の 1 件が先に処理されることがある。
        // その後で登録順が先の 1 件が届いても、先頭は登録順の先頭に替わり、振動は二重に再生しない（AC8 / AC14）。
        val a = alarm("a")
        val b = alarm("b")
        repository.save(a, now)
        repository.save(b, now.plusSeconds(1))
        repository.fire(b.occurrenceId, b.triggerAt, now)
        harness.coordinator.onFired(b)
        repository.fire(a.occurrenceId, a.triggerAt, now)
        harness.coordinator.onFired(a)

        assertEquals("occ-a", harness.coordinator.active?.occurrenceId)
        assertEquals(listOf("occ-b", "occ-a"), harness.overlay.shown.map { it.occurrenceId })
        assertEquals("同時発火の振動は 1 回だけ", 1, harness.engine.pulses.size)
        assertEquals("occ-a", harness.vibration.activeTarget?.occurrenceId)
    }

    @Test
    fun stoppingWaitingAlarmKeepsFirstAlarmVibrating() = runBlocking {
        // AC8: 待機中の 1 件を通知から止めても先頭の振動は続ける。
        fire(alarm("a"))
        fire(alarm("b", triggerOffsetSeconds = 1))

        harness.coordinator.stop("occ-b")

        assertEquals(listOf("occ-b"), harness.notifier.cancelled)
        assertEquals(listOf("occ-a"), harness.overlay.shown.map { it.occurrenceId })
        assertTrue(harness.overlay.hidden.isEmpty())
        assertEquals(1, harness.engine.pulses.size)
        assertEquals("occ-a", harness.vibration.activeTarget?.occurrenceId)
        assertEquals(1, harness.service.starts)
        assertEquals(0, harness.service.stops)
    }

    @Test
    fun stoppingFirstAlarmPromotesNextWithInitialVibration() = runBlocking {
        // AC8: 先頭を止めると次の 1 件へ移り、その時点で初回の振動を再生する。
        fire(alarm("a"))
        fire(alarm("b", triggerOffsetSeconds = 1))

        harness.coordinator.stop("occ-a")

        // 先頭の入れ替えは同じ窓の中身を差し替えるので、閉じて開き直さない。
        assertEquals(listOf("occ-a", "occ-b"), harness.overlay.shown.map { it.occurrenceId })
        assertTrue(harness.overlay.hidden.isEmpty())
        assertEquals(2, harness.engine.pulses.size)
        assertEquals("occ-b", harness.vibration.activeTarget?.occurrenceId)
        assertEquals("occ-b", harness.coordinator.active?.occurrenceId)
        assertEquals(0, harness.service.stops)
    }

    @Test
    fun stoppingLastAlarmStopsServiceAndVibration() = runBlocking {
        fire(alarm("a"))

        harness.coordinator.stop("occ-a")

        assertNull(harness.coordinator.active)
        assertNull(harness.vibration.activeTarget)
        assertEquals(listOf("occ-a"), harness.overlay.hidden)
        assertEquals(1, harness.service.stops)

        harness.scheduler.advanceTo(120_000)
        assertEquals(1, harness.engine.pulses.size)
    }

    @Test
    fun repeatedStopKeepsResultAndStopsServiceOnce() = runBlocking {
        // AC3: 同じ停止が複数回届いても結果は同じ。
        fire(alarm("a"))

        harness.coordinator.stop("occ-a")
        harness.coordinator.stop("occ-a")

        assertEquals(1, harness.service.stops)
        assertEquals(listOf("occ-a"), harness.notifier.cancelled.distinct())
        assertNull(harness.coordinator.active)
    }

    @Test
    fun refreshActiveReShowsTheOverlayWithoutNewVibration() = runBlocking {
        // ロック解除などで B を出し直すときも、振動は増やさない（AC14）。
        fire(alarm("a"))

        harness.coordinator.refreshActive()

        assertEquals(listOf("occ-a", "occ-a"), harness.overlay.shown.map { it.occurrenceId })
        assertEquals(1, harness.engine.pulses.size)
    }

    @Test
    fun refreshActiveWithoutFiringDoesNothing() = runBlocking {
        harness.coordinator.refreshActive()

        assertTrue(harness.overlay.shown.isEmpty())
        assertTrue(harness.engine.pulses.isEmpty())
    }

    @Test
    fun stoppingWaitingAlarmLeavesTheQueueHeadInPlace() = runBlocking {
        fire(alarm("a"))
        fire(alarm("b", triggerOffsetSeconds = 1))
        assertEquals(listOf("occ-b"), harness.coordinator.waiting.map { it.occurrenceId })

        harness.coordinator.stop("occ-b")

        assertTrue(harness.coordinator.waiting.isEmpty())
        assertEquals(listOf("occ-b"), harness.notifier.cancelled)
        assertEquals("occ-a", harness.coordinator.active?.occurrenceId)
    }
}
