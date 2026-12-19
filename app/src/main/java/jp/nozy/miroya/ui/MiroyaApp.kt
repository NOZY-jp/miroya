package jp.nozy.miroya.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import jp.nozy.miroya.alarm.ExactAlarmRecovery
import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.domain.AlarmState
import jp.nozy.miroya.ui.action.AlarmEditActions
import jp.nozy.miroya.ui.action.AlarmListActions
import jp.nozy.miroya.ui.action.SaveResult
import jp.nozy.miroya.ui.action.ToggleResult
import jp.nozy.miroya.ui.edit.AlarmEditScreen
import jp.nozy.miroya.ui.list.AlarmListScreen
import jp.nozy.miroya.ui.model.AlarmEditDraft
import jp.nozy.miroya.ui.model.AlarmRows
import jp.nozy.miroya.ui.model.PermissionIssue
import jp.nozy.miroya.ui.model.PermissionStatus
import jp.nozy.miroya.ui.permission.FirstRunStore
import jp.nozy.miroya.ui.permission.PermissionStatusSource
import jp.nozy.miroya.ui.permissions.PermissionScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/** 画面（仕様 §1）。 */
sealed interface MiroyaScreen {
    data object AlarmList : MiroyaScreen
    data object AlarmEdit : MiroyaScreen
    data class Permissions(val firstRun: Boolean) : MiroyaScreen
}

/** 画面が必要とする依存。テストでは差し替える。 */
class MiroyaDependencies(
    val listActions: AlarmListActions,
    val editActions: AlarmEditActions,
    val permissionStatus: PermissionStatusSource,
    val firstRunStore: FirstRunStore,
    val exactAlarmRecovery: ExactAlarmRecovery,
    val now: () -> Instant = { Instant.now() },
    val zone: () -> ZoneId = { ZoneId.systemDefault() },
)

/**
 * 3 画面の切り替え（仕様 §1）。
 *
 * 初回だけ S3 を出し、以後は一覧のバナーから開く。復帰・設定画面から戻ったときは権限を読み直し、
 * 正確なアラームの許可が戻っていれば予約を復元する（AC6）。
 */
@Composable
fun MiroyaApp(
    dependencies: MiroyaDependencies,
    onRequestPermission: (PermissionIssue) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val now = dependencies.now
    val zone = dependencies.zone

    var screen by remember { mutableStateOf<MiroyaScreen>(MiroyaScreen.AlarmList) }
    var status by remember { mutableStateOf(PermissionStatus()) }
    var alarms by remember { mutableStateOf<List<Alarm>>(emptyList()) }
    var editing by remember { mutableStateOf<Alarm?>(null) }
    var draft by remember { mutableStateOf<AlarmEditDraft?>(null) }
    var highlight by remember { mutableStateOf<String?>(null) }

    suspend fun reloadAlarms() {
        alarms = dependencies.listActions.load()
    }

    suspend fun refreshPermissions() {
        status = dependencies.permissionStatus.read()
        // AC6: 正確なアラームの許可が戻ったら 1 度だけ復元する。
        dependencies.exactAlarmRecovery.onResume(status.exactAlarmGranted, now())
        reloadAlarms()
    }

    LaunchedEffect(Unit) {
        if (!dependencies.firstRunStore.isPermissionsShown()) {
            screen = MiroyaScreen.Permissions(firstRun = true)
        }
        refreshPermissions()
    }

    // 初回表示・復帰・設定画面から戻ったときに状態を読み直す（§6）。
    val lifecycleOwner = LocalActivity.current as? androidx.lifecycle.LifecycleOwner
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) scope.launch { refreshPermissions() }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    // 保存した行を 1 秒だけ強調する（仕様 §1）。
    LaunchedEffect(highlight) {
        if (highlight != null) {
            delay(1_000)
            highlight = null
        }
    }

    // 正確なアラームが未許可のあいだは「予約できていません」として示す（AC6）。
    val unscheduled = if (status.exactAlarmGranted) {
        emptySet()
    } else {
        alarms.filter { it.enabled && it.state == AlarmState.PENDING }.map { it.occurrenceId }.toSet()
    }
    val rows = AlarmRows.build(
        alarms = alarms,
        now = now(),
        zone = zone(),
        unscheduledOccurrenceIds = unscheduled,
        highlightOccurrenceId = highlight,
    )

    // S3 を閉じるときは戻るキーでも「一覧へ進む」と同じ扱いにする（初回案内を済みにする）。
    val closePermissions: () -> Unit = {
        dependencies.firstRunStore.markPermissionsShown()
        screen = MiroyaScreen.AlarmList
        scope.launch { refreshPermissions() }
    }

    val openList: () -> Unit = {
        editing = null
        draft = null
        screen = MiroyaScreen.AlarmList
        scope.launch { reloadAlarms() }
    }

    when (val current = screen) {
        MiroyaScreen.AlarmList -> AlarmListScreen(
            rows = rows,
            permissions = status,
            onAddAlarm = {
                editing = null
                draft = AlarmEditDraft.new(now(), zone())
                screen = MiroyaScreen.AlarmEdit
            },
            onEditAlarm = { alarm ->
                editing = alarm
                draft = AlarmEditDraft.from(alarm, zone())
                screen = MiroyaScreen.AlarmEdit
            },
            onToggleAlarm = { alarm, enabled ->
                scope.launch {
                    when (dependencies.listActions.setEnabled(alarm, enabled, now())) {
                        is ToggleResult.Applied -> reloadAlarms()

                        // AC10: 期限切れ・停止済みの再利用は編集画面で明示的に再予約する。
                        ToggleResult.NeedsReschedule -> {
                            editing = alarm
                            draft = AlarmEditDraft.from(alarm, zone())
                            screen = MiroyaScreen.AlarmEdit
                        }
                    }
                }
            },
            onStopAlarm = { alarm ->
                scope.launch {
                    dependencies.listActions.stop(alarm.occurrenceId, now())
                    reloadAlarms()
                }
            },
            onOpenPermissions = { screen = MiroyaScreen.Permissions(firstRun = false) },
            modifier = modifier,
        )

        MiroyaScreen.AlarmEdit -> {
            val currentDraft = draft
            if (currentDraft == null) {
                openList()
            } else {
                AlarmEditScreen(
                    draft = currentDraft,
                    preview = currentDraft.preview(now(), zone()),
                    isExisting = editing != null,
                    zone = zone(),
                    onTimeChange = { hour, minute -> draft = currentDraft.withTime(hour, minute) },
                    onInputModeChange = { mode -> draft = currentDraft.withInputMode(mode) },
                    onLabelChange = { label -> draft = currentDraft.withLabel(label) },
                    onVibrateNotificationChange = { enabled ->
                        draft = currentDraft.withVibrateNotification(enabled)
                    },
                    onVibrateOverlayChange = { enabled -> draft = currentDraft.withVibrateOverlay(enabled) },
                    onSave = {
                        scope.launch {
                            val saved = editing
                            when (val result = dependencies.editActions.save(saved, currentDraft, now(), zone())) {
                                is SaveResult.Saved -> {
                                    editing = null
                                    draft = null
                                    screen = MiroyaScreen.AlarmList
                                    reloadAlarms()
                                    highlight = result.alarm.occurrenceId
                                }

                                // 夏時間でその時刻が無い。画面が選び直しを案内する。
                                is SaveResult.NonexistentTime -> Unit
                            }
                        }
                    },
                    onDelete = {
                        scope.launch {
                            editing?.let { dependencies.editActions.delete(it, now()) }
                            openList()
                        }
                    },
                    onBack = openList,
                    modifier = modifier,
                )
            }
        }

        is MiroyaScreen.Permissions -> {
            BackHandler { closePermissions() }
            PermissionScreen(
                status = status,
                onRequest = onRequestPermission,
                onContinue = closePermissions,
                modifier = modifier,
                showClose = !current.firstRun,
                onClose = closePermissions,
            )
        }
    }
}
