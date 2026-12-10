package jp.nozy.miroya.ui.list

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import jp.nozy.miroya.R
import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.ui.model.AlarmRow
import jp.nozy.miroya.ui.model.AlarmScheduleLabel
import jp.nozy.miroya.ui.model.PermissionIssue
import jp.nozy.miroya.ui.model.PermissionStatus

/**
 * S1 アラーム一覧（仕様 §1、AC2 / AC6 / AC9 / AC10）。
 *
 * 時刻を最も大きく出し、発火日・状態・ラベルを同じ行で読めるようにする。発火中の行には「停止」を出す。
 * 権限が足りないときは上部にバナーを出し、タップで S3 へ進める。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmListScreen(
    rows: List<AlarmRow>,
    permissions: PermissionStatus,
    onAddAlarm: () -> Unit,
    onEditAlarm: (Alarm) -> Unit,
    onToggleAlarm: (Alarm, Boolean) -> Unit,
    onStopAlarm: (Alarm) -> Unit,
    onOpenPermissions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val addContentDescription = stringResource(R.string.list_add_content_description)
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.list_title), fontSize = 24.sp) })
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddAlarm,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.semantics {
                    contentDescription = addContentDescription
                },
            ) {
                Text(text = "＋", fontSize = 28.sp)
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (permissions.issues.isNotEmpty()) {
                PermissionBanner(permissions = permissions, onClick = onOpenPermissions)
            }

            if (rows.isEmpty()) {
                EmptyState(onAddAlarm = onAddAlarm)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(rows, key = { it.alarm.occurrenceId }) { row ->
                        AlarmRowCard(
                            row = row,
                            onEdit = { onEditAlarm(row.alarm) },
                            onToggle = { enabled -> onToggleAlarm(row.alarm, enabled) },
                            onStop = { onStopAlarm(row.alarm) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionBanner(
    permissions: PermissionStatus,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            permissions.issues.forEach { issue ->
                Text(
                    text = stringResource(bannerText(issue)),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
            }
            if (permissions.noOutOfAppRoute) {
                // AC9: A も B も使えない = 画面の外では気づけない。
                Text(
                    text = stringResource(R.string.banner_no_route),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text(
                text = stringResource(R.string.list_open_permissions),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

private fun bannerText(issue: PermissionIssue): Int = when (issue) {
    PermissionIssue.NOTIFICATIONS -> R.string.banner_notifications
    PermissionIssue.NOTIFICATION_CHANNEL -> R.string.banner_channel
    PermissionIssue.EXACT_ALARM -> R.string.banner_exact_alarm
    PermissionIssue.OVERLAY -> R.string.banner_overlay
}

private fun stateText(schedule: AlarmScheduleLabel): Int = when (schedule) {
    AlarmScheduleLabel.TODAY, AlarmScheduleLabel.DATE -> R.string.list_state_today
    AlarmScheduleLabel.TOMORROW -> R.string.list_state_tomorrow
    AlarmScheduleLabel.STOPPED -> R.string.list_state_stopped
    AlarmScheduleLabel.EXPIRED -> R.string.list_state_expired
    AlarmScheduleLabel.OFF -> R.string.list_state_off
    AlarmScheduleLabel.NOT_SCHEDULED -> R.string.list_state_not_scheduled
}

@Composable
private fun stateLine(row: AlarmRow): String = when (row.schedule) {
    AlarmScheduleLabel.DATE -> row.dateText.orEmpty()
    else -> stringResource(stateText(row.schedule))
}

@Composable
private fun AlarmRowCard(
    row: AlarmRow,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onStop: () -> Unit,
) {
    val container by animateColorAsState(
        targetValue = if (row.isHighlighted) {
            MaterialTheme.colorScheme.tertiaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        label = "rowHighlight",
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = container),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 時刻と本文のタップで編集を開く。スイッチは独立した操作領域にする。
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(role = Role.Button, onClick = onEdit),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = row.timeText,
                        fontSize = 48.sp,
                        fontWeight = FontWeight.Light,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stateLine(row),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (row.alarm.label.isNotBlank()) {
                        Text(text = row.alarm.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }

                Switch(checked = row.alarm.enabled, onCheckedChange = onToggle)
            }

            if (row.isFiring) {
                // AC2 / AC9: 発火中の行は「停止」を目立たせる。
                Button(
                    onClick = onStop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(R.string.list_stop), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun EmptyState(onAddAlarm: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.list_empty_title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.list_empty_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onAddAlarm) {
                Text(stringResource(R.string.list_add), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
