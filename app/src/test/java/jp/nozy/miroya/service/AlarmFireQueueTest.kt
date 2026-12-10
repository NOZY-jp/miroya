package jp.nozy.miroya.service

import jp.nozy.miroya.domain.Alarm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * 順次発火キュー（§4、AC8）。
 *
 * 発火日時順・同時刻なら登録順の先頭 1 件だけがアクティブになり、停止すると次の 1 件が昇格する。
 */
class AlarmFireQueueTest {

    private val zone = ZoneId.of("Asia/Tokyo")
    private val base = Instant.parse("2026-12-10T00:00:00Z")

    private fun item(id: String, triggerOffsetSeconds: Long, registeredOffsetSeconds: Long): FiringItem =
        FiringItem(
            alarm = Alarm(
                id = "alarm-$id",
                occurrenceId = "occ-$id",
                triggerAt = base.plusSeconds(triggerOffsetSeconds),
                timeZone = zone,
            ),
            registeredAt = base.plusSeconds(registeredOffsetSeconds),
        )

    @Test
    fun firstItemBecomesActive() {
        val queue = AlarmFireQueue()
        val first = item("a", 0, 0)

        val change = queue.add(first)

        assertEquals(ActiveChange.Promoted(first, previousOccurrenceId = null), change)
        assertSame(first, queue.active)
        assertTrue(queue.waiting.isEmpty())
    }

    @Test
    fun secondItemWaits() {
        val queue = AlarmFireQueue()
        val first = item("a", 0, 0)
        val second = item("b", 0, 5)

        queue.add(first)
        val change = queue.add(second)

        assertEquals(ActiveChange.Unchanged, change)
        assertSame(first, queue.active)
        assertEquals(listOf(second), queue.waiting)
    }

    @Test
    fun earlierTriggerAtTakesOverTheActiveSlot() {
        val queue = AlarmFireQueue()
        val later = item("late", 60, 0)
        val earlier = item("early", 0, 5)

        queue.add(later)
        val change = queue.add(earlier)

        assertEquals(ActiveChange.Promoted(earlier, previousOccurrenceId = "occ-late"), change)
        assertSame(earlier, queue.active)
    }

    @Test
    fun sameTriggerAtOrdersByRegistration() {
        val queue = AlarmFireQueue()
        val registeredSecond = item("second", 0, 10)
        val registeredFirst = item("first", 0, 1)

        queue.add(registeredSecond)
        queue.add(registeredFirst)

        assertEquals(listOf("occ-first", "occ-second"), queue.order().map { it.alarm.occurrenceId })
        assertSame(registeredFirst, queue.active)
    }

    @Test
    fun duplicateAddIsIgnored() {
        val queue = AlarmFireQueue()
        val first = item("a", 0, 0)

        queue.add(first)
        val change = queue.add(first)

        assertEquals(ActiveChange.Unchanged, change)
        assertEquals(1, queue.order().size)
    }

    @Test
    fun removingWaitingItemKeepsActiveAndVibrationGoing() {
        // AC8: 待機中の 1 件を通知から止めても先頭の振動は続ける。
        val queue = AlarmFireQueue()
        val first = item("a", 0, 0)
        val second = item("b", 0, 5)
        queue.add(first)
        queue.add(second)

        val change = queue.remove("occ-b")

        assertEquals(ActiveChange.Unchanged, change)
        assertSame(first, queue.active)
        assertFalse(queue.contains("occ-b"))
    }

    @Test
    fun removingActivePromotesNext() {
        val queue = AlarmFireQueue()
        val first = item("a", 0, 0)
        val second = item("b", 0, 5)
        queue.add(first)
        queue.add(second)

        val change = queue.remove("occ-a")

        assertEquals(ActiveChange.Promoted(second, previousOccurrenceId = "occ-a"), change)
        assertSame(second, queue.active)
    }

    @Test
    fun removingLastActiveClears() {
        val queue = AlarmFireQueue()
        queue.add(item("a", 0, 0))

        val change = queue.remove("occ-a")

        assertEquals(ActiveChange.Cleared(previousOccurrenceId = "occ-a"), change)
        assertNull(queue.active)
        assertTrue(queue.isEmpty())
    }

    @Test
    fun removingUnknownItemChangesNothing() {
        val queue = AlarmFireQueue()
        val first = item("a", 0, 0)
        queue.add(first)

        assertEquals(ActiveChange.Unchanged, queue.remove("occ-unknown"))
        assertSame(first, queue.active)
    }
}
