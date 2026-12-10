package jp.nozy.miroya.alarm

import android.content.Context
import jp.nozy.miroya.data.AlarmRepositories
import jp.nozy.miroya.domain.AlarmRepository
import jp.nozy.miroya.notification.SystemAlarmNotifier
import jp.nozy.miroya.overlay.NoOpOverlayPresenter
import jp.nozy.miroya.overlay.OverlayPresenter
import jp.nozy.miroya.service.AlarmFireQueue
import jp.nozy.miroya.service.AlarmForegroundCoordinator
import jp.nozy.miroya.service.AndroidForegroundServiceController
import jp.nozy.miroya.service.ForegroundServiceController
import jp.nozy.miroya.vibration.AndroidVibrationEngine
import jp.nozy.miroya.vibration.ElapsedRealtimeClock
import jp.nozy.miroya.vibration.HandlerPulseScheduler
import jp.nozy.miroya.vibration.SystemVibrationAvailability
import jp.nozy.miroya.vibration.VibrationController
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

    /** オーバーレイ B の表示。#6 で実装する。 */
    fun overlay(): OverlayPresenter = NoOpOverlayPresenter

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
            availability = SystemVibrationAvailability(context.applicationContext),
        ).also { vibrationController = it }
    }

    fun firingCoordinator(context: Context): AlarmForegroundCoordinator = AlarmForegroundCoordinator(
        repository = repository(context),
        notifier = notifier(context),
        service = foregroundService(context),
        overlay = overlay(),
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

    /** 再起動・権限回復・アプリ復帰時の復元。 */
    suspend fun restore(context: Context, now: Instant): RestoreReport =
        restorer(context).restore(now)

    /** 端末モードや通知・重複表示の状態が変わったときの再判定（AC12 / AC15）。 */
    fun recheckVibrationConditions(context: Context) {
        vibration(context).onConditionsChanged()
    }
}
