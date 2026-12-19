package jp.nozy.miroya.alarm

import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.domain.AlarmState
import jp.nozy.miroya.domain.InMemoryAlarmStorage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * 起動時・正確なアラーム許可回復時の復元（仕様 §1・§6、AC4 / AC6）。
 *
 * 初回は許可状態に関係なく 1 回復元し、同じ状態が続く間は何もしない。
 * 未許可でも期限切れへの更新は行い、未来分の登録だけをブロックする。
 */
class ExactAlarmRecoveryTest {

    private val now = Instant.parse("2026-12-10T00:00:00Z")

    private val calls = mutableListOf<Instant>()
    private val recovery = ExactAlarmRecovery { at ->
        calls += at
        RestoreReport(scheduled = 1)
    }

    @Test
    fun restoresOnTheFirstCheckWhenAllowed() = runBlocking {
        val report = recovery.onResume(exactAlarmGranted = true, now = now)

        assertEquals(RestoreReport(scheduled = 1), report)
        assertEquals(listOf(now), calls)
    }

    @Test
    fun restoresOnTheFirstCheckWhenDenied() = runBlocking {
        // AC4: 未許可のコールドスタートでも期限切れ更新のため初回は復元を呼ぶ。
        val report = recovery.onResume(exactAlarmGranted = false, now = now)

        assertEquals(RestoreReport(scheduled = 1), report)
        assertEquals(listOf(now), calls)
    }

    @Test
    fun doesNotRestoreAgainWhileThePermissionStaysGranted() = runBlocking {
        recovery.onResume(exactAlarmGranted = true, now = now)

        assertNull(recovery.onResume(exactAlarmGranted = true, now = now.plusSeconds(60)))
        assertEquals(1, calls.size)
    }

    @Test
    fun doesNotRestoreAgainWhileThePermissionStaysDeniedAfterTheFirstCheck() = runBlocking {
        recovery.onResume(exactAlarmGranted = false, now = now)

        assertNull(recovery.onResume(exactAlarmGranted = false, now = now.plusSeconds(60)))
        assertEquals(1, calls.size)
    }

    @Test
    fun restoresOnceWhenThePermissionIsRecovered() = runBlocking {
        // AC6: 未許可の初回 → 権限回復ブロードキャスト → 画面復帰の順でも復元は各入口で重複しない。
        recovery.onResume(exactAlarmGranted = false, now = now)

        assertEquals(
            RestoreReport(scheduled = 1),
            recovery.onResume(exactAlarmGranted = true, now = now.plusSeconds(30)),
        )
        assertNull(recovery.onResume(exactAlarmGranted = true, now = now.plusSeconds(60)))
        assertEquals(2, calls.size)
    }

    @Test
    fun restoresOnlyOnceWhenTheScreenIsRecreated() = runBlocking {
        // 起動と回転で画面が作り直されても、復元は 1 回だけ（AC6 の取りこぼしと二重登録の防止）。
        // 同じインスタンスを画面の作り直しの間で共有する前提をここで固定する。
        recovery.onResume(exactAlarmGranted = true, now = now)
        recovery.onResume(exactAlarmGranted = true, now = now.plusSeconds(1))
        recovery.onResume(exactAlarmGranted = true, now = now.plusSeconds(2))

        assertEquals(1, calls.size)
    }

    @Test
    fun restoresAgainAfterThePermissionIsLostAndRecovered() = runBlocking {
        recovery.onResume(exactAlarmGranted = true, now = now)
        recovery.onResume(exactAlarmGranted = false, now = now.plusSeconds(30))

        recovery.onResume(exactAlarmGranted = true, now = now.plusSeconds(60))

        assertEquals(2, calls.size)
    }

    @Test
    fun deniedColdStartExpiresPastPendingAndBlocksFuture() = runBlocking {
        // AC4 / AC6: 未許可のコールドスタートでも期限切れは反映し、未来分は許可が戻るまで登録しない。
        val zone = ZoneId.of("Asia/Tokyo")
        val repository = AlarmRepository.create(InMemoryAlarmStorage())
        val gateway = FakeAlarmClockGateway(exactAlarmAllowed = false)
        repository.save(
            Alarm(
                id = "past",
                occurrenceId = "occ-past",
                triggerAt = now.minusSeconds(60),
                timeZone = zone,
                updatedAt = now,
            ),
            now,
        )
        repository.save(
            Alarm(
                id = "future",
                occurrenceId = "occ-future",
                triggerAt = now.plusSeconds(3600),
                timeZone = zone,
                updatedAt = now,
            ),
            now,
        )
        val restorer = AlarmRestorer(repository, AlarmScheduler(gateway))
        val coldStartRecovery = ExactAlarmRecovery { at -> restorer.restore(at) }

        val report = coldStartRecovery.onResume(exactAlarmGranted = false, now = now)!!

        assertEquals(0, report.scheduled)
        assertEquals(1, report.expired)
        assertEquals(1, report.blockedByPermission)
        assertEquals(AlarmState.EXPIRED, repository.get("past")!!.state)
        assertEquals(AlarmState.PENDING, repository.get("future")!!.state)
        assertTrue(gateway.scheduled.isEmpty())
        assertNull(coldStartRecovery.onResume(exactAlarmGranted = false, now = now.plusSeconds(1)))

        gateway.exactAlarmAllowed = true
        val recovered = coldStartRecovery.onResume(exactAlarmGranted = true, now = now.plusSeconds(2))!!

        assertEquals(1, recovered.scheduled)
        assertEquals(setOf("occ-future"), gateway.scheduled.keys)
        assertEquals(AlarmState.EXPIRED, repository.get("past")!!.state)
    }
}
