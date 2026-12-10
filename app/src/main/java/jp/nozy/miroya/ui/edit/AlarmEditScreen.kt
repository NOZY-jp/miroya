package jp.nozy.miroya.ui.edit

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import jp.nozy.miroya.R
import jp.nozy.miroya.ui.model.AlarmEditDraft
import jp.nozy.miroya.ui.model.EditPreview
import jp.nozy.miroya.ui.model.TimeInputMode
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PREVIEW_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("M月d日(E) HH:mm", Locale.JAPAN)

/**
 * S2 アラーム編集（仕様 §1・§4・§5、AC10 / AC12 / AC16 / AC17）。
 *
 * 最初に時刻を選ぶ。時計盤と数字入力を切り替えても選択時刻は保持され、保存前に確定する発火日時が見える。
 * ラベル・振動だけの変更では発火日時を維持し、時刻を変えたときは新しい発火日時で予約し直す。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmEditScreen(
    draft: AlarmEditDraft,
    preview: EditPreview,
    isExisting: Boolean,
    onTimeChange: (hour: Int, minute: Int) -> Unit,
    onInputModeChange: (TimeInputMode) -> Unit,
    onLabelChange: (String) -> Unit,
    onVibrateNotificationChange: (Boolean) -> Unit,
    onVibrateOverlayChange: (Boolean) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    val requestBack: () -> Unit = {
        if (draft.hasUnsavedChanges()) showDiscardDialog = true else onBack()
    }
    BackHandler(onBack = requestBack)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(
                            if (isExisting) R.string.edit_title_existing else R.string.edit_title_new,
                        ),
                        fontSize = 22.sp,
                    )
                },
                navigationIcon = {
                    TextButton(onClick = requestBack) {
                        Text(stringResource(R.string.back_content_description))
                    }
                },
                actions = {
                    if (isExisting) {
                        TextButton(onClick = { showDeleteDialog = true }) {
                            Text(stringResource(R.string.edit_delete), color = MaterialTheme.colorScheme.error)
                        }
                    }
                },
            )
        },
        bottomBar = {
            Surface(shadowElevation = 8.dp) {
                Button(
                    onClick = onSave,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .testTag(TAG_SAVE),
                ) {
                    Text(stringResource(R.string.edit_save), fontSize = 20.sp)
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TimeSection(
                draft = draft,
                onTimeChange = onTimeChange,
                onInputModeChange = onInputModeChange,
            )

            PreviewText(preview = preview, zone = zone)

            OutlinedTextField(
                value = draft.label,
                onValueChange = onLabelChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TAG_LABEL),
                label = { Text(stringResource(R.string.edit_label)) },
                placeholder = { Text(stringResource(R.string.edit_label_placeholder)) },
                singleLine = true,
                supportingText = {
                    Text(
                        stringResource(
                            R.string.edit_label_support,
                            draft.normalizedLabel().length,
                        ),
                    )
                },
            )

            VibrationSection(
                draft = draft,
                onVibrateNotificationChange = onVibrateNotificationChange,
                onVibrateOverlayChange = onVibrateOverlayChange,
            )
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.edit_delete_title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDelete()
                    },
                ) {
                    Text(stringResource(R.string.edit_delete_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.edit_delete_cancel))
                }
            },
        )
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(stringResource(R.string.edit_discard_title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardDialog = false
                        onBack()
                    },
                ) {
                    Text(stringResource(R.string.edit_discard_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text(stringResource(R.string.edit_discard_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeSection(
    draft: AlarmEditDraft,
    onTimeChange: (Int, Int) -> Unit,
    onInputModeChange: (TimeInputMode) -> Unit,
) {
    // 入力方式を切り替えても同じ state を使うので、選んだ時刻は保持される（仕様 §1）。
    val pickerState = rememberTimePickerState(
        initialHour = draft.hour,
        initialMinute = draft.minute,
        is24Hour = true,
    )
    LaunchedEffect(pickerState.hour, pickerState.minute) {
        if (pickerState.hour != draft.hour || pickerState.minute != draft.minute) {
            onTimeChange(pickerState.hour, pickerState.minute)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = draft.inputMode == TimeInputMode.DIAL,
                onClick = { onInputModeChange(TimeInputMode.DIAL) },
                label = { Text(stringResource(R.string.edit_mode_dial)) },
            )
            FilterChip(
                selected = draft.inputMode == TimeInputMode.KEYBOARD,
                onClick = { onInputModeChange(TimeInputMode.KEYBOARD) },
                label = { Text(stringResource(R.string.edit_mode_keyboard)) },
            )
        }

        when (draft.inputMode) {
            TimeInputMode.DIAL -> TimePicker(state = pickerState)
            TimeInputMode.KEYBOARD -> TimeInput(state = pickerState)
        }
    }
}

@Composable
private fun PreviewText(preview: EditPreview, zone: ZoneId) {
    val text = when (preview) {
        is EditPreview.Ready -> stringResource(
            R.string.edit_preview,
            PREVIEW_FORMAT.format(preview.triggerAt.atZone(zone)),
        )

        is EditPreview.Nonexistent -> stringResource(
            R.string.edit_preview_nonexistent,
            PREVIEW_FORMAT_TIME.format(preview.suggestedTime),
        )
    }

    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(TAG_PREVIEW),
        style = MaterialTheme.typography.titleMedium,
        color = if (preview is EditPreview.Nonexistent) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    )
}

private val PREVIEW_FORMAT_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm", Locale.JAPAN)

@Composable
private fun VibrationSection(
    draft: AlarmEditDraft,
    onVibrateNotificationChange: (Boolean) -> Unit,
    onVibrateOverlayChange: (Boolean) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.edit_how_to_ring),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
            )
            SwitchRow(
                title = stringResource(R.string.edit_vibrate_notification),
                note = stringResource(R.string.edit_vibrate_notification_note),
                checked = draft.vibrateNotification,
                onCheckedChange = onVibrateNotificationChange,
                tag = TAG_VIBRATE_NOTIFICATION,
            )
            SwitchRow(
                title = stringResource(R.string.edit_vibrate_overlay),
                note = stringResource(R.string.edit_vibrate_overlay_note),
                checked = draft.vibrateOverlay,
                onCheckedChange = onVibrateOverlayChange,
                tag = TAG_VIBRATE_OVERLAY,
            )
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    note: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = note,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag),
        )
    }
}

/** テストから参照するタグ。 */
const val TAG_SAVE = "edit_save"
const val TAG_LABEL = "edit_label"
const val TAG_PREVIEW = "edit_preview"
const val TAG_VIBRATE_NOTIFICATION = "edit_vibrate_notification"
const val TAG_VIBRATE_OVERLAY = "edit_vibrate_overlay"
