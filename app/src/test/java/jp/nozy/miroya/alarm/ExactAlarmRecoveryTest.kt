package jp.nozy.miroya.alarm

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * 正確なアラームの許可が戻ったときの復元（仕様 §1・§6、AC6）。
 *
 * 初回と、未許可 → 許可に変わったときだけ復元し、同じ状態が続く間は何もしない（重複させない）。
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
    fun doesNotRestoreAgainWhileThePermissionStaysGranted() = runBlocking {
        recovery.onResume(exactAlarmGranted = true, now = now)

        assertNull(recovery.onResume(exactAlarmGranted = true, now = now.plusSeconds(60)))
        assertEquals(1, calls.size)
    }

    @Test
    fun staysQuietWhileThePermissionIsDenied() = runBlocking {
        assertNull(recovery.onResume(exactAlarmGranted = false, now = now))
        assertNull(recovery.onResume(exactAlarmGranted = false, now = now.plusSeconds(60)))

        assertTrue(calls.isEmpty())
    }

    @Test
    fun restoresOnceWhenThePermissionIsRecovered() = runBlocking {
        // AC6: 許可が戻ったら将来の有効な予約を復元する。
        recovery.onResume(exactAlarmGranted = false, now = now)

        assertEquals(RestoreReport(scheduled = 1), recovery.onResume(exactAlarmGranted = true, now = now.plusSeconds(30)))
        assertNull(recovery.onResume(exactAlarmGranted = true, now = now.plusSeconds(60)))
        assertEquals(1, calls.size)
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
}
