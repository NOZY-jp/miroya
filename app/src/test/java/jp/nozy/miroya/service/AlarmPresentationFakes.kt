package jp.nozy.miroya.service

import jp.nozy.miroya.domain.Alarm
import jp.nozy.miroya.notification.AlarmNotifier
import jp.nozy.miroya.overlay.OverlayPresenter
import jp.nozy.miroya.vibration.FakeClock
import jp.nozy.miroya.vibration.FakeVibrationEngine
import jp.nozy.miroya.vibration.ManualPulseScheduler
import jp.nozy.miroya.vibration.MutableAvailability
import jp.nozy.miroya.vibration.VibrationController
import jp.nozy.miroya.vibration.VibrationPattern

/** テスト用の通知。投稿・取消の順番を記録する。 */
class FakeAlarmNotifier : AlarmNotifier {
    val posted = mutableListOf<Alarm>()
    val cancelled = mutableListOf<String>()

    override suspend fun post(alarm: Alarm) {
        posted += alarm
    }

    override suspend fun cancel(occurrenceId: String) {
        cancelled += occurrenceId
    }
}

/** テスト用の前面サービス制御。 */
class FakeForegroundService : ForegroundServiceController {
    var starts = 0
        private set
    var stops = 0
        private set

    override fun start() {
        starts += 1
    }

    override fun stop() {
        stops += 1
    }
}

/** テスト用のオーバーレイ境界（#6 で実装する部分）。 */
class FakeOverlayPresenter : OverlayPresenter {
    val shown = mutableListOf<Alarm>()
    val hidden = mutableListOf<String>()

    override suspend fun onActive(alarm: Alarm) {
        shown += alarm
    }

    override suspend fun hide(occurrenceId: String) {
        hidden += occurrenceId
    }
}

/** 振動・通知・サービス・オーバーレイをまとめて組み立てるテスト用の束。 */
class AlarmPresentationHarness(
    repository: jp.nozy.miroya.domain.AlarmRepository,
) {
    val clock = FakeClock()
    val scheduler = ManualPulseScheduler(clock)
    val engine = FakeVibrationEngine(clock)
    val availability = MutableAvailability()
    val vibration = VibrationController(engine, scheduler, clock, availability)
    val notifier = FakeAlarmNotifier()
    val service = FakeForegroundService()
    val overlay = FakeOverlayPresenter()

    val coordinator = AlarmForegroundCoordinator(
        repository = repository,
        notifier = notifier,
        service = service,
        overlay = overlay,
        vibration = vibration,
    )

    /** 1 周期分（30 秒）進める。 */
    fun advanceOneCycle() {
        scheduler.advanceTo(clock.nowMillis + VibrationPattern.INTERVAL_MILLIS)
    }
}
