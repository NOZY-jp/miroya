package jp.nozy.miroya.vibration

/** 単調増加の時計。テストでは手動で進める。 */
fun interface MonotonicClock {
    fun elapsedMillis(): Long
}

/** 取り消せる予約。 */
fun interface Cancellable {
    fun cancel()
}

/** 1 回だけ実行する遅延実行。正確なアラームは使わない（§5.1）。 */
fun interface PulseScheduler {
    fun schedule(delayMillis: Long, action: () -> Unit): Cancellable
}

/** 振動の実行役。[VibrationController] から波形を渡されるだけ。 */
interface VibrationEngine {
    fun vibrate(waveform: LongArray)

    fun cancel()
}
