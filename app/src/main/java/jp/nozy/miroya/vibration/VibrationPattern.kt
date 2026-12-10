package jp.nozy.miroya.vibration

/**
 * 振動の 1 パターンと周期（仕様 §5.1 で固定）。
 *
 * 1 秒 = 150ms 振動 → 150ms 休み → 150ms 振動 → 150ms 休み → 400ms 振動。
 * 発火時に 1 回、その後は停止まで 30 秒ごとに 1 回だけ再生する。
 */
object VibrationPattern {
    /** 発火から次の再生までの間隔。 */
    const val INTERVAL_MILLIS: Long = 30_000L

    /** 1 パターンの長さ。 */
    const val TOTAL_MILLIS: Long = 1_000L

    /** `Vibrator` に渡す波形。先頭は待ち時間。 */
    val waveform: LongArray = longArrayOf(0L, 150L, 150L, 150L, 150L, 400L)
}
