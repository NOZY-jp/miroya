package jp.nozy.miroya.vibration

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** 本番用の [VibrationEngine]。端末のバイブレータに波形を渡すだけで、音は出さない（AC5）。 */
class AndroidVibrationEngine(context: Context) : VibrationEngine {

    private val vibrator: Vibrator? =
        context.applicationContext.getSystemService(VibratorManager::class.java)?.defaultVibrator

    override fun vibrate(waveform: LongArray) {
        val target = vibrator ?: return
        if (!target.hasVibrator()) return
        target.vibrate(VibrationEffect.createWaveform(waveform, -1))
    }

    override fun cancel() {
        vibrator?.cancel()
    }
}
