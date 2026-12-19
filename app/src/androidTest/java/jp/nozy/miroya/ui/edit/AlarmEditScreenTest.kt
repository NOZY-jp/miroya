package jp.nozy.miroya.ui.edit

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import jp.nozy.miroya.R
import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.ui.model.AlarmEditDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZoneId

/**
 * S2 アラーム編集の表示と操作（仕様 §1・§4・§5、AC12 / AC16 / AC17）。
 */
@RunWith(AndroidJUnit4::class)
class AlarmEditScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val zone = ZoneId.of("Asia/Tokyo")
    private val now: Instant = Instant.parse("2026-12-10T00:00:00Z")

    private fun str(id: Int): String = context.getString(id)

    private fun existingAlarm() = Alarm(
        id = "alarm-a",
        occurrenceId = "occ-a",
        triggerAt = Instant.parse("2026-12-11T03:34:00Z"),
        timeZone = zone,
        label = "薬",
    )

    private fun setContent(
        initial: AlarmEditDraft,
        isExisting: Boolean = true,
        onSave: () -> Unit = {},
        onDelete: () -> Unit = {},
        onBack: () -> Unit = {},
    ) {
        composeRule.setContent {
            var draft by remember { mutableStateOf(initial) }
            AlarmEditScreen(
                draft = draft,
                preview = draft.preview(now, zone),
                isExisting = isExisting,
                zone = zone,
                onTimeChange = { hour, minute -> draft = draft.withTime(hour, minute) },
                onInputModeChange = { mode -> draft = draft.withInputMode(mode) },
                onLabelChange = { label -> draft = draft.withLabel(label) },
                onVibrateNotificationChange = { enabled -> draft = draft.withVibrateNotification(enabled) },
                onVibrateOverlayChange = { enabled -> draft = draft.withVibrateOverlay(enabled) },
                onSave = onSave,
                onDelete = onDelete,
                onBack = onBack,
            )
        }
    }

    @Test
    fun previewsTheTriggerAndKeepsTheTimeWhenSwitchingInputMode() {
        // 仕様 §1: 方式を切り替えても選んだ時刻を保持し、保存前に発火日を見せる。
        setContent(AlarmEditDraft.from(existingAlarm(), zone))

        // 時刻は 12:34。今日（12/10 09:00 JST）より後なので今日の発火になる。
        val preview = str(R.string.edit_preview).format("12月10日(木) 12:34")
        composeRule.onNodeWithText(preview).assertIsDisplayed()

        composeRule.onNodeWithText(str(R.string.edit_mode_dial)).assertIsSelected()
        composeRule.onNodeWithText(str(R.string.edit_mode_keyboard)).performClick()
        composeRule.onNodeWithText(str(R.string.edit_mode_keyboard)).assertIsSelected()

        composeRule.onNodeWithText(preview).assertIsDisplayed()
    }

    @Test
    fun keepsTheTimeAfterSwitchingBackToTheDial() {
        setContent(AlarmEditDraft.new(now, zone).withTime(12, 34))

        val preview = str(R.string.edit_preview).format("12月10日(木) 12:34")
        composeRule.onNodeWithText(preview).assertIsDisplayed()

        composeRule.onNodeWithText(str(R.string.edit_mode_keyboard)).performClick()
        composeRule.onNodeWithText(str(R.string.edit_mode_dial)).performClick()

        composeRule.onNodeWithText(preview).assertIsDisplayed()
    }

    @Test
    fun defaultsBothVibrationSwitchesOnAndTogglesThem() {
        // AC12: 既定は両方 ON。片方だけ OFF にできる。
        setContent(AlarmEditDraft.from(existingAlarm(), zone))

        composeRule.onNodeWithTag(TAG_VIBRATE_NOTIFICATION).assertIsOn()
        composeRule.onNodeWithTag(TAG_VIBRATE_OVERLAY).assertIsOn()

        composeRule.onNodeWithTag(TAG_VIBRATE_OVERLAY).performScrollTo().performClick()

        composeRule.onNodeWithTag(TAG_VIBRATE_NOTIFICATION).assertIsOn()
        composeRule.onNodeWithTag(TAG_VIBRATE_OVERLAY).assertIsOff()
    }

    @Test
    fun editsTheLabelAndSaves() {
        var saved = false
        setContent(AlarmEditDraft.from(existingAlarm(), zone), onSave = { saved = true })

        composeRule.onNodeWithTag(TAG_LABEL).performTextReplacement("会議")
        composeRule.onNodeWithTag(TAG_SAVE).performClick()

        assertTrue(saved)
    }

    @Test
    fun deletesOnlyAfterTheConfirmationDialog() {
        // AC16: 削除は確認ダイアログを経る。
        var deleted = false
        setContent(AlarmEditDraft.from(existingAlarm(), zone), onDelete = { deleted = true })

        composeRule.onNodeWithText(str(R.string.edit_delete)).performClick()
        composeRule.onNodeWithText(str(R.string.edit_delete_title)).assertIsDisplayed()
        assertFalse(deleted)

        composeRule.onNode(
            hasText(str(R.string.edit_delete_confirm)) and hasAnyAncestor(isDialog()),
        ).performClick()

        assertTrue(deleted)
    }

    @Test
    fun cancellingTheDialogKeepsTheAlarm() {
        var deleted = false
        setContent(AlarmEditDraft.from(existingAlarm(), zone), onDelete = { deleted = true })

        composeRule.onNodeWithText(str(R.string.edit_delete)).performClick()
        composeRule.onNodeWithText(str(R.string.edit_delete_cancel)).performClick()

        assertFalse(deleted)
        composeRule.onNodeWithText(str(R.string.edit_delete_title)).assertDoesNotExist()
    }

    @Test
    fun doesNotOfferDeleteForANewAlarm() {
        setContent(AlarmEditDraft.new(now, zone), isExisting = false)

        composeRule.onNodeWithText(str(R.string.edit_delete)).assertDoesNotExist()
        composeRule.onNodeWithText(str(R.string.edit_title_new)).assertIsDisplayed()
    }

    @Test
    fun asksBeforeDiscardingChanges() {
        var backed = false
        setContent(AlarmEditDraft.from(existingAlarm(), zone), onBack = { backed = true })

        composeRule.onNodeWithTag(TAG_LABEL).performTextReplacement("会議")
        composeRule.onNodeWithText(str(R.string.back_content_description)).performClick()

        composeRule.onNodeWithText(str(R.string.edit_discard_title)).assertIsDisplayed()

        composeRule.onNodeWithText(str(R.string.edit_discard_cancel)).performClick()
        assertFalse(backed)

        composeRule.onNodeWithText(str(R.string.back_content_description)).performClick()
        composeRule.onNodeWithText(str(R.string.edit_discard_confirm)).performClick()

        assertTrue(backed)
    }

    @Test
    fun goesBackWithoutAskingWhenNothingChanged() {
        var backed = false
        setContent(AlarmEditDraft.from(existingAlarm(), zone), onBack = { backed = true })

        composeRule.onNodeWithText(str(R.string.back_content_description)).performClick()

        assertTrue(backed)
        composeRule.onNodeWithText(str(R.string.edit_discard_title)).assertDoesNotExist()
    }

    @Test
    fun showsTheLabelLimit() {
        setContent(AlarmEditDraft.from(existingAlarm(), zone))

        composeRule.onNodeWithText(str(R.string.edit_label_support).format(1)).assertIsDisplayed()
        assertEquals("薬", existingAlarm().label)
    }
}
