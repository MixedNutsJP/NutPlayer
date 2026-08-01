package com.mixednuts.nutplayer.playback.effect.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 係数の設計。RBJ Audio EQ Cookbook 準拠（docs/07-audio-dsp.md §3）。
 *
 * 結果は引数の [BiquadCoefficients] へ書き込む。戻り値で新しいオブジェクトを返さないのは、
 * オーディオスレッドで割り当てを起こさないため（docs/06 §7.2）。
 */
object BiquadDesigner {

    /**
     * 中心周波数の上限。Nyquist に近づけると係数が発散する。
     * 44.1 kHz で Filter を 20 kHz まで掃引したときにここで止まる。
     */
    const val MAX_FREQUENCY_RATIO: Double = 0.45

    /** これ未満のゲインは恒等として扱い、演算を省く。 */
    private const val NEGLIGIBLE_GAIN_DB = 1e-4

    fun peaking(
        target: BiquadCoefficients,
        frequencyHz: Double,
        sampleRateHz: Int,
        q: Double,
        gainDb: Double,
    ) {
        if (abs(gainDb) < NEGLIGIBLE_GAIN_DB) {
            target.setIdentity()
            return
        }
        val a = amplitude(gainDb)
        val w0 = angularFrequency(frequencyHz, sampleRateHz)
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q)

        target.set(
            b0 = 1.0 + alpha * a,
            b1 = -2.0 * cosW0,
            b2 = 1.0 - alpha * a,
            a0 = 1.0 + alpha / a,
            a1 = -2.0 * cosW0,
            a2 = 1.0 - alpha / a,
        )
    }

    fun lowShelf(
        target: BiquadCoefficients,
        frequencyHz: Double,
        sampleRateHz: Int,
        slope: Double,
        gainDb: Double,
    ) {
        if (abs(gainDb) < NEGLIGIBLE_GAIN_DB) {
            target.setIdentity()
            return
        }
        val a = amplitude(gainDb)
        val w0 = angularFrequency(frequencyHz, sampleRateHz)
        val cosW0 = cos(w0)
        val alpha = shelfAlpha(sin(w0), a, slope)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha

        target.set(
            b0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha),
            b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0),
            b2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha),
            a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha,
            a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0),
            a2 = (a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha,
        )
    }

    fun highShelf(
        target: BiquadCoefficients,
        frequencyHz: Double,
        sampleRateHz: Int,
        slope: Double,
        gainDb: Double,
    ) {
        if (abs(gainDb) < NEGLIGIBLE_GAIN_DB) {
            target.setIdentity()
            return
        }
        val a = amplitude(gainDb)
        val w0 = angularFrequency(frequencyHz, sampleRateHz)
        val cosW0 = cos(w0)
        val alpha = shelfAlpha(sin(w0), a, slope)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha

        target.set(
            b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha),
            b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0),
            b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha),
            a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha,
            a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0),
            a2 = (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha,
        )
    }

    fun lowPass(
        target: BiquadCoefficients,
        frequencyHz: Double,
        sampleRateHz: Int,
        q: Double,
    ) {
        val w0 = angularFrequency(frequencyHz, sampleRateHz)
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q)

        target.set(
            b0 = (1.0 - cosW0) / 2.0,
            b1 = 1.0 - cosW0,
            b2 = (1.0 - cosW0) / 2.0,
            a0 = 1.0 + alpha,
            a1 = -2.0 * cosW0,
            a2 = 1.0 - alpha,
        )
    }

    fun highPass(
        target: BiquadCoefficients,
        frequencyHz: Double,
        sampleRateHz: Int,
        q: Double,
    ) {
        val w0 = angularFrequency(frequencyHz, sampleRateHz)
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q)

        target.set(
            b0 = (1.0 + cosW0) / 2.0,
            b1 = -(1.0 + cosW0),
            b2 = (1.0 + cosW0) / 2.0,
            a0 = 1.0 + alpha,
            a1 = -2.0 * cosW0,
            a2 = 1.0 - alpha,
        )
    }

    /** A = 10^(gainDb/40)。peaking と shelving で使う振幅。 */
    private fun amplitude(gainDb: Double): Double = Math.pow(10.0, gainDb / 40.0)

    /** Nyquist を超えないようクランプしてから角周波数へ。 */
    private fun angularFrequency(frequencyHz: Double, sampleRateHz: Int): Double {
        val limit = sampleRateHz * MAX_FREQUENCY_RATIO
        return 2.0 * PI * frequencyHz.coerceIn(1.0, limit) / sampleRateHz
    }

    private fun shelfAlpha(sinW0: Double, a: Double, slope: Double): Double =
        (sinW0 / 2.0) * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0)
}
