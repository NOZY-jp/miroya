package jp.nozy.miroya

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.lifecycleScope
import jp.nozy.miroya.alarm.AlarmRuntime
import jp.nozy.miroya.alarm.ExactAlarmRecovery
import jp.nozy.miroya.notification.SystemAlarmNotifier
import jp.nozy.miroya.ui.MiroyaApp
import jp.nozy.miroya.ui.MiroyaDependencies
import jp.nozy.miroya.ui.action.AlarmEditActions
import jp.nozy.miroya.ui.action.AlarmListActions
import jp.nozy.miroya.ui.model.PermissionIssue
import jp.nozy.miroya.ui.permission.AndroidPermissionStatusSource
import jp.nozy.miroya.ui.permission.SharedPreferencesFirstRunStore
import jp.nozy.miroya.ui.theme.MiroyaTheme
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * アプリの唯一の Activity。
 *
 * S1 一覧・S2 編集・S3 権限案内を Compose で組み立てる（仕様 §1）。
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val listActions = AlarmListActions(
            repository = AlarmRuntime.repository(this),
            scheduleCoordinator = AlarmRuntime.scheduleCoordinator(this),
            stopUseCase = AlarmRuntime.stopUseCase(this),
        )
        val editActions = AlarmEditActions(
            repository = AlarmRuntime.repository(this),
            scheduleCoordinator = AlarmRuntime.scheduleCoordinator(this),
        )
        val permissionStatus = AndroidPermissionStatusSource(this)
        val firstRunStore = SharedPreferencesFirstRunStore(this)
        val recovery = ExactAlarmRecovery { at -> AlarmRuntime.restore(this, at) }

        setContent {
            MiroyaTheme {
                val context = LocalContext.current
                val activity = context as? Activity
                val notificationLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission(),
                ) { }

                val dependencies = remember {
                    MiroyaDependencies(
                        listActions = listActions,
                        editActions = editActions,
                        permissionStatus = permissionStatus,
                        firstRunStore = firstRunStore,
                        exactAlarmRecovery = recovery,
                    )
                }

                MiroyaApp(
                    dependencies = dependencies,
                    onRequestPermission = { issue ->
                        when (issue) {
                            PermissionIssue.NOTIFICATIONS ->
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)

                            PermissionIssue.NOTIFICATION_CHANNEL ->
                                activity?.startActivity(notificationChannelSettings(context))

                            PermissionIssue.EXACT_ALARM ->
                                activity?.startActivity(exactAlarmSettings(context))

                            PermissionIssue.OVERLAY ->
                                activity?.startActivity(overlaySettings(context))
                        }
                    },
                )
            }
        }

        // 再起動直後の復元（AC4 / AC6）。画面側の復帰時点検と合わせて 1 度だけ登録し直す。
        lifecycleScope.launch {
            AlarmRuntime.restore(applicationContext, Instant.now())
        }
        // 通知・重ね表示・端末モードが変わっている可能性があるので振動の可否を判定し直す（AC12 / AC15）。
        AlarmRuntime.recheckVibrationConditions(applicationContext)
    }
}

/** 通知チャンネルの設定画面（通知の設定への導線）。 */
private fun notificationChannelSettings(context: Context): Intent =
    Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .putExtra(Settings.EXTRA_CHANNEL_ID, SystemAlarmNotifier.CHANNEL_FIRE)

/** 正確なアラームの許可画面（AC6）。 */
private fun exactAlarmSettings(context: Context): Intent =
    Intent(
        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
        Uri.fromParts("package", context.packageName, null),
    )

/** 重ねて表示の許可画面。 */
private fun overlaySettings(context: Context): Intent =
    Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.fromParts("package", context.packageName, null),
    )
