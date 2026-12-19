package jp.nozy.miroya.vibration

/**
 * アプリ内で 1 つだけ動く振動コントローラ（仕様 §5.1・§5.2、AC13 / AC14 / AC15）。
 *
 * - 対象（発火中の先頭 1 件）が変わったときだけ、その場で 1 パターンを再生する。
 * - その後は停止まで 30 秒ごとに 1 回。遅れた周期の分をまとめて再生しない。
 * - 停止・取消・抑止モードへの変化では、再生中の振動を即時に打ち切る。
 * - 経路（通知 A / オーバーレイ B）とスイッチの判定は [VibrationPolicy] に任せる。
 *
 * 再生は [PulseScheduler]（本番は Handler）で回す。`AlarmManager` は使わない。
 */
class VibrationController(
    private val engine: VibrationEngine,
    private val scheduler: PulseScheduler,
    private val clock: MonotonicClock,
    private val availability: VibrationAvailabilitySource,
    private val intervalMillis: Long = VibrationPattern.INTERVAL_MILLIS,
) {

    /** 振動の対象になっている予約。停止していれば null。 */
    var activeTarget: VibrationTarget? = null
        private set

    private var pulseStartedAtMillis: Long? = null
    private var nextPulseAtMillis: Long? = null
    private var pendingTick: Cancellable? = null

    /** いま 1 パターン（1 秒）を再生中か。 */
    val isPulsing: Boolean
        get() = pulseStartedAtMillis?.let { clock.elapsedMillis() - it < VibrationPattern.TOTAL_MILLIS } == true

    /**
     * 振動の対象を差し替える。null で停止。
     *
     * 同じ予約を再度渡しても再生は増やさない（AC14）。別の予約に変わったときは、
     * その時点の初回 1 回を再生して周期をやり直す（AC8 の昇格）。
     */
    fun onActiveChanged(target: VibrationTarget?) {
        if (target == null) {
            clear()
            return
        }

        val current = activeTarget
        if (current != null && current.occurrenceId == target.occurrenceId) {
            // スイッチの変更だけ反映する。再生は増やさない。
            activeTarget = target
            return
        }

        stopPulse()
        cancelTick()
        activeTarget = target
        nextPulseAtMillis = clock.elapsedMillis()
        runTick()
    }

    /**
     * 到着順が前後した同時発火で、すでに動いている先頭より前の 1 件が届いたときの差し替え。
     *
     * 発火バッチですでにパルスを再生・予約済みなら、そのパルスを維持して二重再生しない（AC8 / AC14）。
     * 直前の先頭が振動対象でなかった場合だけ、新しい先頭の初回パルスを即時に始める。
     */
    fun onActiveInserted(target: VibrationTarget) {
        val current = activeTarget
        if (current != null && current.occurrenceId == target.occurrenceId) {
            activeTarget = target
            return
        }

        activeTarget = target
        if (!VibrationPolicy.allows(target, availability.current())) {
            stopPulse()
            return
        }
        if (isPulsing || pulseStartedAtMillis != null) return

        cancelTick()
        nextPulseAtMillis = clock.elapsedMillis()
        runTick()
    }

    /**
     * 端末モード・経路の可否が変わったときに呼ぶ（AC12 / AC15）。
     *
     * 抑止されたら再生中の振動を打ち切る。抑止が解けたときに再生中でも予約済みでもなければ、
     * その場で 1 回再生して周期に入る。
     */
    fun onConditionsChanged() {
        val target = activeTarget ?: return
        if (!VibrationPolicy.allows(target, availability.current())) {
            stopPulse()
            return
        }
        if (isPulsing || pendingTick != null) return
        nextPulseAtMillis = clock.elapsedMillis()
        runTick()
    }

    private fun runTick() {
        val due = nextPulseAtMillis ?: return
        val now = clock.elapsedMillis()

        // 遅れて実行された周期は 1 回だけ再生し、過ぎた刻みは飛ばして次の周期に合わせる（AC13）。
        var next = due + intervalMillis
        if (next <= now) {
            val missedIntervals = (now - due) / intervalMillis
            next = due + intervalMillis * (missedIntervals + 1)
        }

        tryPulse()
        nextPulseAtMillis = next
        pendingTick = scheduler.schedule(maxOf(0L, next - clock.elapsedMillis())) {
            pendingTick = null
            runTick()
        }
    }

    private fun tryPulse() {
        val target = activeTarget ?: return
        if (!VibrationPolicy.allows(target, availability.current())) return
        engine.vibrate(VibrationPattern.waveform)
        pulseStartedAtMillis = clock.elapsedMillis()
    }

    private fun stopPulse() {
        if (isPulsing) engine.cancel()
        pulseStartedAtMillis = null
    }

    private fun cancelTick() {
        pendingTick?.cancel()
        pendingTick = null
    }

    private fun clear() {
        stopPulse()
        cancelTick()
        activeTarget = null
        nextPulseAtMillis = null
    }
}
