package jp.nozy.miroya.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import jp.nozy.miroya.MainActivity
import jp.nozy.miroya.R
import jp.nozy.miroya.data.AlarmRepositories
import jp.nozy.miroya.ui.edit.TAG_PREVIEW
import jp.nozy.miroya.ui.edit.TAG_SAVE
import jp.nozy.miroya.ui.permission.SharedPreferencesFirstRunStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 実依存（MainActivity）での一連の操作（仕様 §9 の検証順 1）。
 *
 * 「＋」から作成、時計盤と数字入力の切り替えで時刻が保たれること、保存、一覧の時刻タップでの編集、
 * 一覧のスイッチでの有効・無効、削除の確認までを、画面の実物で通す。
 */
@RunWith(AndroidJUnit4::class)
class MainActivityFlowTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repository = FakeAlarmRepository()

    @Before
    fun prepare() {
        AlarmRepositories.overrideForTest(repository)
        // 初回の権限案内は出さない（S3 は PermissionScreenTest / MiroyaAppTest で見る）。
        SharedPreferencesFirstRunStore(context).markPermissionsShown()
    }

    @After
    fun cleanUp() {
        AlarmRepositories.overrideForTest(null)
        context.getSharedPreferences("miroya_ui", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun str(id: Int): String = context.getString(id)

    private fun waitForText(text: String) {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun createsEditsTogglesAndDeletesThroughTheRealScreens() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText(str(R.string.list_title))

            // S1「＋」→ S2 新規。既定は 1 時間後。
            composeRule.onNodeWithContentDescription(str(R.string.list_add_content_description)).performClick()
            waitForText(str(R.string.edit_title_new))
            val previewBefore = previewText()
            assertEquals("発火: ", previewBefore.take(4))

            // 時計盤 → 数字入力 → 時計盤。方式を変えても時刻と発火日時は変わらない。
            composeRule.onNodeWithText(str(R.string.edit_mode_keyboard)).performClick()
            composeRule.waitForIdle()
            assertEquals(previewBefore, previewText())
            composeRule.onNodeWithText(str(R.string.edit_mode_dial)).performClick()
            composeRule.waitForIdle()
            assertEquals(previewBefore, previewText())

            // 保存すると一覧に戻り、その時刻の行が出る。
            composeRule.onNodeWithTag(TAG_SAVE).performClick()
            waitForText(str(R.string.list_title))
            val timeText = previewBefore.substringAfterLast(' ')
            waitForText(timeText)

            // 一覧の時刻タップで既存の編集を開く。
            composeRule.onNodeWithText(timeText).performClick()
            waitForText(str(R.string.edit_title_existing))

            // 削除は確認ダイアログを経て一覧から消える（AC16）。
            composeRule.onNodeWithText(str(R.string.edit_delete)).performClick()
            waitForText(str(R.string.edit_delete_title))
            composeRule.onNode(
                hasText(str(R.string.edit_delete_confirm)) and hasAnyAncestor(isDialog()),
            ).performClick()
            waitForText(str(R.string.list_title))
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithText(timeText).fetchSemanticsNodes().isEmpty()
            }
            composeRule.onNodeWithText(str(R.string.list_empty_title)).assertIsDisplayed()
        }
    }

    @Test
    fun togglingTheSwitchKeepsTheListScreen() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForText(str(R.string.list_title))
            composeRule.onNodeWithContentDescription(str(R.string.list_add_content_description)).performClick()
            waitForText(str(R.string.edit_title_new))
            val preview = previewText()
            composeRule.onNodeWithTag(TAG_SAVE).performClick()
            waitForText(str(R.string.list_title))
            val timeText = preview.substringAfterLast(' ')

            // 一覧のスイッチは一覧に留まったまま切り替える（AC10）。
            composeRule.onNode(isToggleable()).performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithText(str(R.string.list_title)).assertIsDisplayed()
            waitForText(str(R.string.list_state_off))
            waitForText(timeText)
        }
    }

    private fun previewText(): String =
        composeRule.onNodeWithTag(TAG_PREVIEW).fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .joinToString(separator = "") { it.text }
}
