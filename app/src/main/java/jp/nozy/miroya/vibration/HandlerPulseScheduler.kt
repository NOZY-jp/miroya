package jp.nozy.miroya.vibration

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** 本番用の [PulseScheduler]。Handler で 1 回だけ遅延実行する（`AlarmManager` は使わない）。 */
class HandlerPulseScheduler(
    private val handler: Handler = Handler(Looper.getMainLooper()),
) : PulseScheduler {

    override fun schedule(delayMillis: Long, action: () -> Unit): Cancellable {
        val runnable = Runnable { action() }
        handler.postDelayed(runnable, delayMillis)
        return Cancellable { handler.removeCallbacks(runnable) }
    }
}

/** `SystemClock.elapsedRealtime` を使う単調時計。 */
val ElapsedRealtimeClock: MonotonicClock = MonotonicClock { SystemClock.elapsedRealtime() }
