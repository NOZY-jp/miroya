package jp.nozy.miroya.ui.permissions

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import jp.nozy.miroya.R
import jp.nozy.miroya.ui.model.PermissionIssue
import jp.nozy.miroya.ui.model.PermissionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * S3 権限案内の表示と導線（仕様 §1・§6、AC6 / AC9）。
 */
@RunWith(AndroidJUnit4::class)
class PermissionScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun str(id: Int): String = context.getString(id)

    private fun setContent(
        status: PermissionStatus,
        onRequest: (PermissionIssue) -> Unit = {},
        onContinue: () -> Unit = {},
    ) {
        composeRule.setContent {
            PermissionScreen(status = status, onRequest = onRequest, onContinue = onContinue)
        }
    }

    @Test
    fun explainsAllThreePermissionsInOneSentenceEach() {
        // 仕様 §1 の文言をそのまま出す。
        setContent(PermissionStatus(false, true, false, false))

        composeRule.onNodeWithText(str(R.string.permissions_notifications)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.permissions_notifications_body)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.permissions_exact_alarm)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.permissions_exact_alarm_body)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.permissions_overlay)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.permissions_overlay_body)).assertIsDisplayed()
    }

    @Test
    fun requestsOnlyTheMissingPermissions() {
        val requested = mutableListOf<PermissionIssue>()
        setContent(PermissionStatus(true, true, false, false), onRequest = { requested += it })

        composeRule.onNodeWithTag(TAG_ALLOW_EXACT).performClick()
        composeRule.onNodeWithTag(TAG_ALLOW_OVERLAY).performClick()

        assertEquals(listOf(PermissionIssue.EXACT_ALARM, PermissionIssue.OVERLAY), requested)
        composeRule.onNodeWithTag(TAG_ALLOW_NOTIFICATIONS).assertDoesNotExist()
    }

    @Test
    fun showsGrantedInsteadOfTheButton() {
        setContent(PermissionStatus(true, true, true, true))

        composeRule.onAllNodesWithText(str(R.string.permissions_granted)).assertCountEquals(3)
        composeRule.onNodeWithTag(TAG_ALLOW_NOTIFICATIONS).assertDoesNotExist()
    }

    @Test
    fun continuesToTheListWithoutGranting() {
        // 許可しなくても一覧へ進める。
        var continued = false
        setContent(PermissionStatus(false, true, false, false), onContinue = { continued = true })

        composeRule.onNodeWithTag(TAG_CONTINUE).performClick()

        assertTrue(continued)
    }

    @Test
    fun warnsWhenNeitherNotificationNorOverlayWorks() {
        setContent(PermissionStatus(false, false, true, false))

        composeRule.onNodeWithText(str(R.string.permissions_no_route)).assertIsDisplayed()
    }

    @Test
    fun doesNotWarnWhenOneRouteWorks() {
        setContent(PermissionStatus(true, true, true, false))

        composeRule.onNodeWithText(str(R.string.permissions_no_route)).assertDoesNotExist()
    }
}

/** 権限ごとの「許可する」ボタンのタグ（画面側と合わせる）。 */
private const val TAG_ALLOW_NOTIFICATIONS = "permissions_allow_NOTIFICATIONS"
private const val TAG_ALLOW_EXACT = "permissions_allow_EXACT_ALARM"
private const val TAG_ALLOW_OVERLAY = "permissions_allow_OVERLAY"
