package jp.nozy.miroya.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import jp.nozy.miroya.MainActivity
import jp.nozy.miroya.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 骨格の起動確認。AVD を起動して `./gradlew :app:connectedDebugAndroidTest` で実行する。
 */
@RunWith(AndroidJUnit4::class)
class MiroyaPlaceholderScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun placeholderScreen_showsTitleAndBody() {
        val title = composeRule.activity.getString(R.string.placeholder_title)
        val body = composeRule.activity.getString(R.string.placeholder_body)

        composeRule.onNodeWithText(title).assertIsDisplayed()
        composeRule.onNodeWithText(body).assertIsDisplayed()
    }
}
