package jp.nozy.miroya.ui.permissions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import jp.nozy.miroya.R
import jp.nozy.miroya.ui.model.PermissionGuide
import jp.nozy.miroya.ui.model.PermissionIssue
import jp.nozy.miroya.ui.model.PermissionStatus

/**
 * S3 権限案内（仕様 §1・§6、AC6 / AC9）。
 *
 * 権限ごとに「なぜ必要か」を 1 文で示し、「許可する」から要求または OS の設定画面へ進む。
 * 許可しなくても「一覧へ進む」で先に進める（黙って失敗させず、一覧のバナーで示す）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionScreen(
    status: PermissionStatus,
    onRequest: (PermissionIssue) -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
    showClose: Boolean = false,
    onClose: () -> Unit = {},
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.permissions_title), fontSize = 22.sp) },
                navigationIcon = {
                    if (showClose) {
                        TextButton(onClick = onClose) {
                            Text(stringResource(R.string.back_content_description))
                        }
                    }
                },
            )
        },
        bottomBar = {
            Column(modifier = Modifier.padding(16.dp)) {
                Button(
                    onClick = onContinue,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(TAG_CONTINUE),
                ) {
                    Text(stringResource(R.string.permissions_continue), fontSize = 20.sp)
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.permissions_intro),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (status.noOutOfAppRoute) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.permissions_no_route),
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            PermissionGuide.rows(status).forEach { row ->
                PermissionCard(
                    issue = row.issue,
                    done = row.done,
                    onRequest = { onRequest(row.issue) },
                )
            }
        }
    }
}

@Composable
private fun PermissionCard(
    issue: PermissionIssue,
    done: Boolean,
    onRequest: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(titleText(issue)),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = stringResource(bodyText(issue)),
                style = MaterialTheme.typography.bodyLarge,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (done) {
                    Text(
                        text = stringResource(R.string.permissions_granted),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Button(
                        onClick = onRequest,
                        modifier = Modifier.testTag("permissions_allow_${issue.name}"),
                    ) {
                        Text(stringResource(R.string.permissions_allow))
                    }
                }
            }
        }
    }
}

private fun titleText(issue: PermissionIssue): Int = when (issue) {
    PermissionIssue.NOTIFICATIONS, PermissionIssue.NOTIFICATION_CHANNEL -> R.string.permissions_notifications
    PermissionIssue.EXACT_ALARM -> R.string.permissions_exact_alarm
    PermissionIssue.OVERLAY -> R.string.permissions_overlay
}

private fun bodyText(issue: PermissionIssue): Int = when (issue) {
    PermissionIssue.NOTIFICATIONS, PermissionIssue.NOTIFICATION_CHANNEL ->
        R.string.permissions_notifications_body
    PermissionIssue.EXACT_ALARM -> R.string.permissions_exact_alarm_body
    PermissionIssue.OVERLAY -> R.string.permissions_overlay_body
}

/** S3 のテスト用タグ。 */
const val TAG_CONTINUE = "permissions_continue"
