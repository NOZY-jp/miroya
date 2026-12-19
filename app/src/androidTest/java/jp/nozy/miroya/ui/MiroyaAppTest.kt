package jp.nozy.miroya.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import jp.nozy.miroya.R
import jp.nozy.miroya.alarm.AlarmClockGateway
import jp.nozy.miroya.alarm.AlarmRequest
import jp.nozy.miroya.alarm.AlarmRestorer
import jp.nozy.miroya.alarm.AlarmScheduler
import jp.nozy.miroya.alarm.ExactAlarmRecovery
import jp.nozy.miroya.alarm.RestoreReport
import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.domain.AlarmState
import jp.nozy.miroya.ui.edit.TAG_LABEL
import jp.nozy.miroya.ui.edit.TAG_SAVE
import jp.nozy.miroya.ui.model.PermissionStatus
import jp.nozy.miroya.ui.permission.InMemoryFirstRunStore
import jp.nozy.miroya.ui.permissions.TAG_CONTINUE
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZoneId

/**
 * 3 画面の遷移（仕様 §1、AC6 / AC9）。
 *
 * 初回だけ S3 を出し、以後は一覧から始まる。バナーからいつでも S3 へ行ける。
 */
@RunWith(AndroidJUnit4::class)
class MiroyaAppTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val zone = ZoneId.of("Asia/Tokyo")
    private val now: Instant = Instant.parse("2026-12-10T00:00:00Z")

    private fun str(id: Int): String = context.getString(id)

    private fun setApp(
        repository: AlarmRepository = FakeAlarmRepository(),
        store: InMemoryFirstRunStore = InMemoryFirstRunStore(),
        status: PermissionStatus = PermissionStatus(true, true, true, true),
        exactAlarmRecovery: ExactAlarmRecovery = ExactAlarmRecovery { RestoreReport() },
        onRequestPermission: (jp.nozy.miroya.ui.model.PermissionIssue) -> Unit = {},
    ) {
        composeRule.setContent {
            MiroyaApp(
                dependencies = MiroyaDependencies(
                    listActions = testListActions(repository),
                    editActions = testEditActions(repository),
                    permissionStatus = { status },
                    firstRunStore = store,
                    exactAlarmRecovery = exactAlarmRecovery,
                    now = { now },
                    zone = { zone },
                ),
                onRequestPermission = onRequestPermission,
            )
        }
    }

    @Test
    fun showsThePermissionsOnFirstLaunchAndThenTheList() {
        val store = InMemoryFirstRunStore()
        setApp(store = store)

        composeRule.onNodeWithText(str(R.string.permissions_title)).assertIsDisplayed()
        composeRule.onNodeWithTag(TAG_CONTINUE).performClick()

        composeRule.onNodeWithText(str(R.string.list_empty_title)).assertIsDisplayed()
        assertTrue(store.isPermissionsShown())
    }

    @Test
    fun pressingBackOnTheFirstGuideMarksItShownAndShowsTheList() {
        // 戻るキーで閉じても初回案内は済みにする（次の起動で繰り返さない）。
        val store = InMemoryFirstRunStore()
        setApp(store = store)
        composeRule.onNodeWithText(str(R.string.permissions_title)).assertIsDisplayed()

        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(str(R.string.list_title)).assertIsDisplayed()
        assertTrue(store.isPermissionsShown())
    }

    @Test
    fun startsOnTheListWhenTheGuideWasAlreadyShown() {
        setApp(store = InMemoryFirstRunStore(shown = true))

        composeRule.onNodeWithText(str(R.string.list_title)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.permissions_title)).assertDoesNotExist()
    }

    @Test
    fun opensTheGuideFromTheBanner() {
        // AC6 / AC9: 未許可の経路はバナーから S3 へ。
        setApp(
            store = InMemoryFirstRunStore(shown = true),
            status = PermissionStatus(true, true, true, false),
        )

        composeRule.onNodeWithText(str(R.string.banner_overlay)).performClick()

        composeRule.onNodeWithText(str(R.string.permissions_title)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.permissions_overlay_body)).assertIsDisplayed()
    }

    @Test
    fun createsAnAlarmFromTheFabAndReturnsToTheList() {
        setApp(store = InMemoryFirstRunStore(shown = true))

        composeRule.onNodeWithText(str(R.string.list_add)).performClick()
        composeRule.onNodeWithText(str(R.string.edit_title_new)).assertIsDisplayed()

        composeRule.onNodeWithTag(TAG_LABEL).performTextReplacement("起床")
        composeRule.onNodeWithTag(TAG_SAVE).performClick()

        // 既定は 1 時間後（2026-12-10 10:00 JST）。
        composeRule.onNodeWithText("10:00").assertIsDisplayed()
        composeRule.onNodeWithText("起床").assertIsDisplayed()
    }

    @Test
    fun opensTheEditScreenWhenTappingARow() {
        setApp(store = InMemoryFirstRunStore(shown = true))
        composeRule.onNodeWithText(str(R.string.list_add)).performClick()
        composeRule.onNodeWithTag(TAG_SAVE).performClick()

        composeRule.onNodeWithText("10:00").performClick()

        composeRule.onNodeWithText(str(R.string.edit_title_existing)).assertIsDisplayed()
    }

    @Test
    fun deniedColdStartExpiresPastPendingAndShowsExpired() {
        // AC4: 正確なアラーム未許可のコールドスタートでも、期限切れは一覧に反映される。
        val repository = FakeAlarmRepository(
            listOf(
                Alarm(
                    id = "past",
                    occurrenceId = "occ-past",
                    triggerAt = now.minusSeconds(60),
                    timeZone = zone,
                    updatedAt = now,
                ),
            ),
        )
        val gateway = object : AlarmClockGateway {
            override fun canScheduleExactAlarms(): Boolean = false
            override fun setAlarmClock(request: AlarmRequest) = error("未許可では登録しない")
            override fun cancel(request: AlarmRequest) = Unit
        }
        val restorer = AlarmRestorer(repository, AlarmScheduler(gateway))

        setApp(
            repository = repository,
            store = InMemoryFirstRunStore(shown = true),
            status = PermissionStatus(
                notificationsGranted = true,
                exactAlarmGranted = false,
                overlayGranted = true,
            ),
            exactAlarmRecovery = ExactAlarmRecovery { restorer.restore(it) },
        )
        composeRule.waitForIdle()

        assertEquals(AlarmState.EXPIRED, runBlocking { repository.get("past")?.state })
        composeRule.onNodeWithText(str(R.string.list_state_expired)).assertIsDisplayed()
    }
}
