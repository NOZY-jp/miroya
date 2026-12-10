package jp.nozy.miroya.vibration

/** テスト用の時計。秒を任意に進められる。 */
class FakeClock(var nowMillis: Long = 0L) : MonotonicClock {
    override fun elapsedMillis(): Long = nowMillis
}

/**
 * テスト用のスケジューラ。[clock] と協調して「指定時刻に 1 回だけ実行」を再現する。
 *
 * [advanceTo] は時計を進めながら期限の来たタスクを順に実行する。[jumpTo] は時計だけを飛ばし、
 * 遅延して実行された場合（AC13 の「遅れた周期を連続再生しない」）を再現できる。
 */
class ManualPulseScheduler(private val clock: FakeClock) : PulseScheduler {

    private class Task(val dueAtMillis: Long, val action: () -> Unit)

    private val tasks = mutableListOf<Task>()

    /** 未実行タスクのうち最も早いものの、いまからの遅延。 */
    fun pendingDelayMillis(): Long? = tasks.minOfOrNull { it.dueAtMillis - clock.nowMillis }

    fun pendingCount(): Int = tasks.size

    fun advanceTo(targetMillis: Long) {
        while (true) {
            val next = tasks.filter { it.dueAtMillis <= targetMillis }.minByOrNull { it.dueAtMillis } ?: break
            tasks.remove(next)
            clock.nowMillis = next.dueAtMillis
            next.action()
        }
        clock.nowMillis = targetMillis
    }

    /** 時計だけを進める（タスクは期限を過ぎたまま残す）。 */
    fun jumpTo(targetMillis: Long) {
        clock.nowMillis = targetMillis
    }

    /** 期限を過ぎたタスクを、いまの時計のままで実行する（遅延実行の再現）。 */
    fun runDue() {
        while (true) {
            val next = tasks.filter { it.dueAtMillis <= clock.nowMillis }.minByOrNull { it.dueAtMillis } ?: break
            tasks.remove(next)
            next.action()
        }
    }

    override fun schedule(delayMillis: Long, action: () -> Unit): Cancellable {
        val task = Task(clock.nowMillis + delayMillis, action)
        tasks += task
        return Cancellable { tasks.remove(task) }
    }
}

/** テスト用の振動エンジン。再生開始時刻と波形、取消の回数を記録する。 */
class FakeVibrationEngine(private val clock: FakeClock) : VibrationEngine {

    val pulses = mutableListOf<Long>()
    val waveforms = mutableListOf<List<Long>>()
    var cancelCount = 0
        private set
    var isRunning = false
        private set

    override fun vibrate(waveform: LongArray) {
        pulses += clock.nowMillis
        waveforms += waveform.toList()
        isRunning = true
    }

    override fun cancel() {
        if (isRunning) {
            cancelCount += 1
        }
        isRunning = false
    }
}

/** テスト用の端末状態。フィールドを書き換えてモード変化を再現する。 */
class MutableAvailability(
    var hasVibrator: Boolean = true,
    var mode: VibrationMode = VibrationMode.NORMAL,
    var deviceVibrationEnabled: Boolean = true,
    var dndAllowsVibration: Boolean = true,
    var notificationPathAvailable: Boolean = true,
    var overlayPathAvailable: Boolean = false,
) : VibrationAvailabilitySource {
    override fun current(): VibrationAvailability = VibrationAvailability(
        hasVibrator = hasVibrator,
        mode = mode,
        deviceVibrationEnabled = deviceVibrationEnabled,
        dndAllowsVibration = dndAllowsVibration,
        notificationPathAvailable = notificationPathAvailable,
        overlayPathAvailable = overlayPathAvailable,
    )
}
