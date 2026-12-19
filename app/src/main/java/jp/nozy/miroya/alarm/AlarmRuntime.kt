package jp.nozy.miroya.alarm

import android.content.Context
import androidx.annotation.VisibleForTesting
import jp.nozy.miroya.data.AlarmRepositories
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.notification.SystemAlarmNotifier
import jp.nozy.miroya.overlay.OverlayAvailability
import jp.nozy.miroya.overlay.OverlayController
import jp.nozy.miroya.overlay.OverlayPresenter
import jp.nozy.miroya.overlay.SystemOverlayAvailability
import jp.nozy.miroya.overlay.WindowManagerOverlayWindow
import jp.nozy.miroya.service.AlarmFireQueue
import jp.nozy.miroya.service.AlarmForegroundCoordinator
import jp.nozy.miroya.service.AndroidForegroundServiceController
import jp.nozy.miroya.service.ForegroundServiceController
import jp.nozy.miroya.vibration.AndroidVibrationEngine
import jp.nozy.miroya.vibration.ElapsedRealtimeClock
import jp.nozy.miroya.vibration.HandlerPulseScheduler
import jp.nozy.miroya.vibration.SystemVibrationAvailability
import jp.nozy.miroya.vibration.VibrationController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * Android 側の部品（レシーバー・画面）が使う組み立て。ドメインの規則は各クラスに置いたまま、ここで結線する。
 *
 * 発火キューと振動コントローラはプロセスで 1 つ。「発火中は 1 つの制御だけが振動する」（AC14）をここで担保する。
 */
object AlarmRuntime {

    fun repository(context: Context): AlarmRepository = AlarmRepositories.get(context)

    fun scheduler(context: Context): AlarmScheduler =
        AlarmScheduler(SystemAlarmClockGateway(context.applicationContext))

    fun notifier(context: Context): SystemAlarmNotifier = SystemAlarmNotifier(context)

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var overlay: OverlayController? = null

    /** オーバーレイ B の表示制御（プロセスで 1 つ）。 */
    fun overlayController(context: Context): OverlayController {
        overlay?.let { return it }
        val app = context.applicationContext
        return synchronized(this) {
            overlay ?: OverlayController(
                window = WindowManagerOverlayWindow(app),
                availability = SystemOverlayAvailability(app),
                onStopRequested = { occurrenceId ->
                    // B の「停止」も通知 A と同じ停止経路を通す（AC3 / AC11）。
                    appScope.launch { stopUseCase(app).stop(occurrenceId, Instant.now()) }
                },
            ).also { overlay = it }
        }
    }

    fun overlay(context: Context): OverlayPresenter = overlayController(context)

    /**
     * 実際に B を出せるか（設定の許可とロック解除、直近の表示失敗を反映）。
     *
     * 振動の可否（AC12）もこの値を見る。
     */
    fun overlayAvailability(context: Context): OverlayAvailability =
        OverlayAvailability { overlayController(context).canShowOverlay() }

    fun foregroundService(context: Context): ForegroundServiceController =
        AndroidForegroundServiceController(context.applicationContext)

    @Volatile
    private var firingQueue: AlarmFireQueue? = null

    private fun queue(): AlarmFireQueue = firingQueue ?: synchronized(this) {
        firingQueue ?: AlarmFireQueue().also { firingQueue = it }
    }

    @Volatile
    private var vibrationController: VibrationController? = null

    fun vibration(context: Context): VibrationController = vibrationController ?: synchronized(this) {
        vibrationController ?: VibrationController(
            engine = AndroidVibrationEngine(context.applicationContext),
            scheduler = HandlerPulseScheduler(),
            clock = ElapsedRealtimeClock,
            availability = SystemVibrationAvailability(
                context.applicationContext,
                overlayAvailability(context.applicationContext),
            ),
        ).also { vibrationController = it }
    }

    fun firingCoordinator(context: Context): AlarmForegroundCoordinator = AlarmForegroundCoordinator(
        repository = repository(context),
        notifier = notifier(context),
        service = foregroundService(context),
        overlay = overlay(context),
        vibration = vibration(context),
        queue = queue(),
    )

    fun stopUseCase(context: Context): AlarmStopUseCase =
        AlarmStopUseCase(repository(context), firingCoordinator(context))

    fun scheduleCoordinator(context: Context): AlarmScheduleCoordinator = AlarmScheduleCoordinator(
        repository = repository(context),
        scheduler = scheduler(context),
        firingStop = stopUseCase(context),
    )

    fun fireUseCase(context: Context): AlarmFireUseCase =
        AlarmFireUseCase(repository(context), firingCoordinator(context))

    fun restorer(context: Context): AlarmRestorer = AlarmRestorer(repository(context), scheduler(context))

    @Volatile
    private var exactAlarmRecoveryInstance: ExactAlarmRecovery? = null

    /**
     * 起動時の復元の入り口（プロセスで 1 つ）。
     *
     * 画面は Activity の再生成（回転）のたびに作り直されるが、復元はプロセスで 1 回に固定する（AC6）。
     */
    fun exactAlarmRecovery(context: Context): ExactAlarmRecovery =
        exactAlarmRecoveryInstance ?: synchronized(this) {
            exactAlarmRecoveryInstance ?: ExactAlarmRecovery { at -> restore(context.applicationContext, at) }
                .also { exactAlarmRecoveryInstance = it }
        }

    private val restoreCount = java.util.concurrent.atomic.AtomicInteger()

    /** 再起動・権限回復・アプリ復帰時の復元。 */
    suspend fun restore(context: Context, now: Instant): RestoreReport {
        restoreCount.incrementAndGet()
        return restorer(context).restore(now)
    }

    /** 復元が走った回数（AVD テストで二重実行を検出する）。 */
    @VisibleForTesting
    fun restoreCountForTest(): Int = restoreCount.get()

    @VisibleForTesting
    fun resetRestoreCountForTest() {
        restoreCount.set(0)
    }

    /** 端末モードや通知・重複表示の状態が変わったときの再判定（AC12 / AC15）。 */
    fun recheckVibrationConditions(context: Context) {
        vibration(context).onConditionsChanged()
    }

    /** ロック解除などで B を出せるようになったときの表示し直し（AC2）。 */
    fun refreshOverlay(context: Context) {
        val app = context.applicationContext
        appScope.launch { firingCoordinator(app).refreshActive() }
    }
}
