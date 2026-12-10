package jp.nozy.miroya.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import jp.nozy.miroya.MainActivity
import jp.nozy.miroya.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 起動の確認。実際の依存（Room・権限）で落ちないことだけを見る。
 */
@RunWith(AndroidJUnit4::class)
class MainActivityLaunchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchesIntoTheGuideOrTheList() {
        val listTitle = composeRule.activity.getString(R.string.list_title)
        val permissionsTitle = composeRule.activity.getString(R.string.permissions_title)

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText(listTitle).fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithText(permissionsTitle).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
