package jp.nozy.miroya.alarm

import android.app.AlarmManager
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import jp.nozy.miroya.MainActivity
import jp.nozy.miroya.data.AlarmRepositories
import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmState
import jp.nozy.miroya.ui.FakeAlarmRepository
import jp.nozy.miroya.ui.permission.SharedPreferencesFirstRunStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/**
 * 起動時の復元が 1 回だけであること（AC6 の二重実行の解消）。
 *
 * 画面は Activity の再生成（回転）のたびに作り直されるが、復元はプロセスで 1 回だけ行う。
 * 復元の入り口を [ExactAlarmRecovery] 1 つに寄せているので、その共有と回数の両方を見る。
 */
@RunWith(AndroidJUnit4::class)
class ExactAlarmRestoreOnceTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val now = Instant.parse("2026-12-10T00:00:00Z")
    private val repository = FakeAlarmRepository()

    @Before
    fun prepare() {
        AlarmRepositories.overrideForTest(repository)
        SharedPreferencesFirstRunStore(context).markPermissionsShown()
        grantExactAlarm()
        AlarmRuntime.resetRestoreCountForTest()
    }

    @After
    fun clearOverride() {
        AlarmRepositories.overrideForTest(null)
        AlarmRuntime.resetRestoreCountForTest()
        // NOTE: ここで SCHEDULE_EXACT_ALARM を revoked に戻すと、Android 14 が
        // 計装プロセス自体を kill するため戻さない（実行後に adb 側で戻す）。
    }

    private fun runShell(command: String) {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
    }

    private fun grantExactAlarm() {
        runShell("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        assertTrue(
            "正確なアラームの許可を AVD 上で付与できること",
            alarmManager.canScheduleExactAlarms(),
        )
    }

    @Test
    fun everyScreenCreationUsesTheSameRecovery() {
        assertSame(
            "画面を作り直しても同じ復元の入り口を使う",
            AlarmRuntime.exactAlarmRecovery(context),
            AlarmRuntime.exactAlarmRecovery(context),
        )
    }

    @Test
    fun restoresOnceAcrossScreenCreations() = runBlocking {
        val recovery = AlarmRuntime.exactAlarmRecovery(context)
        // 直前の起動で「許可済み」が記録されていても、未許可→許可の変化を作ってから数える。
        recovery.onResume(exactAlarmGranted = false, now = now)
        AlarmRuntime.resetRestoreCountForTest()

        // 起動相当と画面の再生成相当で、同じ入り口を 2 回通す。
        recovery.onResume(exactAlarmGranted = true, now = now)
        recovery.onResume(exactAlarmGranted = true, now = now.plusSeconds(1))

        assertEquals("初回起動と回転で復元は 1 回だけ", 1, AlarmRuntime.restoreCountForTest())
    }

    @Test
    fun recreatingTheActivityDoesNotRestoreAgain() {
        // 許可済みの起動で 1 回、画面の再生成後も同じ共有インスタンスが重複を防ぐ。
        val recovery = AlarmRuntime.exactAlarmRecovery(context)
        runBlocking { recovery.onResume(exactAlarmGranted = false, now = now) }
        AlarmRuntime.resetRestoreCountForTest()

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitUntil(timeoutMillis = 10_000) {
                AlarmRuntime.restoreCountForTest() >= 1
            }
            assertEquals("起動時に 1 回は復元している", 1, AlarmRuntime.restoreCountForTest())

            scenario.recreate()
            composeRule.waitForIdle()
            Thread.sleep(500)
            composeRule.waitForIdle()

            assertEquals(
                "画面の再生成で復元を繰り返さない",
                1,
                AlarmRuntime.restoreCountForTest(),
            )
        }
    }

    @Test
    fun deniedFirstCheckStillExpiresPastPendingThroughRuntime() {
        // AC4: 正確なアラーム未許可のコールドスタートでも、初回の復元で期限切れを反映する。
        runBlocking {
            repository.save(
                Alarm(
                    id = "past",
                    occurrenceId = "occ-past",
                    triggerAt = now.minusSeconds(60),
                    timeZone = java.time.ZoneId.of("Asia/Tokyo"),
                    updatedAt = now,
                    state = AlarmState.PENDING,
                ),
                now,
            )
        }
        val freshRecovery = ExactAlarmRecovery { at -> AlarmRuntime.restore(context, at) }
        AlarmRuntime.resetRestoreCountForTest()

        val report = runBlocking { freshRecovery.onResume(exactAlarmGranted = false, now = now) }

        assertEquals(1, AlarmRuntime.restoreCountForTest())
        assertEquals(1, report?.expired)
        assertEquals(AlarmState.EXPIRED, runBlocking { repository.get("past")?.state })
    }
}
