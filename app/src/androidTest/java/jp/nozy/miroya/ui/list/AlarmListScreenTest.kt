package jp.nozy.miroya.ui.list

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import jp.nozy.miroya.R
import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmState
import jp.nozy.miroya.ui.model.AlarmRows
import jp.nozy.miroya.ui.model.PermissionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZoneId

/**
 * S1 アラーム一覧の表示（仕様 §1、AC2 / AC6 / AC9 / AC10）。
 */
@RunWith(AndroidJUnit4::class)
class AlarmListScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val zone = ZoneId.of("Asia/Tokyo")
    private val now: Instant = Instant.parse("2026-12-10T00:00:00Z")

    private fun str(id: Int): String = context.getString(id)

    private fun alarm(
        id: String,
        triggerAt: Instant,
        label: String = "",
        enabled: Boolean = true,
        state: AlarmState = AlarmState.PENDING,
    ) = Alarm(
        id = "alarm-$id",
        occurrenceId = "occ-$id",
        triggerAt = triggerAt,
        timeZone = zone,
        label = label,
        enabled = enabled,
        state = state,
    )

    private fun setContent(
        alarms: List<Alarm> = emptyList(),
        permissions: PermissionStatus = PermissionStatus(true, true, true, true),
        onAdd: () -> Unit = {},
        onEdit: (Alarm) -> Unit = {},
        onToggle: (Alarm, Boolean) -> Unit = { _, _ -> },
        onStop: (Alarm) -> Unit = {},
        onPermissions: () -> Unit = {},
    ) {
        val rows = AlarmRows.build(alarms, now, zone)
        composeRule.setContent {
            AlarmListScreen(
                rows = rows,
                permissions = permissions,
                onAddAlarm = onAdd,
                onEditAlarm = onEdit,
                onToggleAlarm = onToggle,
                onStopAlarm = onStop,
                onOpenPermissions = onPermissions,
            )
        }
    }

    @Test
    fun showsTheTimeAndDayForEachAlarm() {
        setContent(
            alarms = listOf(
                alarm("today", Instant.parse("2026-12-10T03:00:00Z"), label = "薬"),
                alarm("tomorrow", Instant.parse("2026-12-11T04:00:00Z")),
            ),
        )

        composeRule.onNodeWithText("12:00").assertIsDisplayed()
        composeRule.onNodeWithText("13:00").assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.list_state_today)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.list_state_tomorrow)).assertIsDisplayed()
        composeRule.onNodeWithText("薬").assertIsDisplayed()
    }

    @Test
    fun showsTheEmptyStateWithAnAddButton() {
        var added = false
        setContent(onAdd = { added = true })

        composeRule.onNodeWithText(str(R.string.list_empty_title)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.list_add)).performClick()

        assertTrue(added)
    }

    @Test
    fun showsABannerForEachDeniedPermission() {
        var opened = false
        setContent(
            permissions = PermissionStatus(false, true, false, false),
            onPermissions = { opened = true },
        )

        composeRule.onNodeWithText(str(R.string.banner_notifications)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.banner_exact_alarm)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.banner_overlay)).assertIsDisplayed()
        // AC9: A も B も使えないので、画面外で気づけないことを出す。
        composeRule.onNodeWithText(str(R.string.banner_no_route)).assertIsDisplayed()

        composeRule.onNodeWithText(str(R.string.banner_notifications)).performClick()
        assertTrue(opened)
    }

    @Test
    fun hidesTheBannerWhenEverythingIsAllowed() {
        setContent(alarms = listOf(alarm("a", Instant.parse("2026-12-10T03:00:00Z"))))

        composeRule.onNodeWithText(str(R.string.banner_notifications)).assertDoesNotExist()
    }

    @Test
    fun tapsTheRowToEditAndTheSwitchToToggle() {
        var edited: Alarm? = null
        var toggled: Boolean? = null
        setContent(
            alarms = listOf(alarm("a", Instant.parse("2026-12-10T03:00:00Z"), label = "薬")),
            onEdit = { edited = it },
            onToggle = { _, enabled -> toggled = enabled },
        )

        composeRule.onNodeWithText("12:00").performClick()
        assertEquals("occ-a", edited?.occurrenceId)

        composeRule.onNodeWithText(str(R.string.list_state_today)).performClick()
        assertEquals("occ-a", edited?.occurrenceId)

        composeRule.onNode(isToggleable()).performClick()
        assertEquals(false, toggled)
        composeRule.onNode(isToggleable()).assertIsOn()
    }

    @Test
    fun showsTheSwitchStateOfDisabledAlarms() {
        setContent(alarms = listOf(alarm("a", Instant.parse("2026-12-10T03:00:00Z"), enabled = false)))

        composeRule.onNodeWithText(str(R.string.list_state_stopped)).assertIsDisplayed()
        composeRule.onNode(isToggleable()).assertIsOff()
    }

    @Test
    fun showsTheStopButtonOnlyOnTheFiringRow() {
        var stopped: Alarm? = null
        setContent(
            alarms = listOf(
                alarm("firing", Instant.parse("2026-12-10T00:00:00Z"), state = AlarmState.FIRING),
                alarm("later", Instant.parse("2026-12-11T03:00:00Z")),
            ),
            onStop = { stopped = it },
        )

        composeRule.onNodeWithText(str(R.string.list_stop)).assertIsDisplayed().performClick()

        assertEquals("occ-firing", stopped?.occurrenceId)
    }

    @Test
    fun doesNotShowTheStopButtonWhenNothingFires() {
        setContent(alarms = listOf(alarm("a", Instant.parse("2026-12-11T03:00:00Z"))))

        composeRule.onNodeWithText(str(R.string.list_stop)).assertDoesNotExist()
    }
}
