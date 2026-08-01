package com.mixednuts.nutplayer.playback.effect.dsp

import com.mixednuts.nutplayer.domain.audio.FilterPosition
import kotlin.math.pow

/**
 * IIDX の Filter。1本のスライダーで LPF ↔ バイパス ↔ HPF を掃引する
 * （docs/07-audio-dsp.md §5）。
 *
 * **対数掃引が必須。** 線形にするとスライダーの上半分でしか音が変わらない。
 */
class FilterStage {

    private val coefficients = BiquadCoefficients()
    private val states = Array(EffectFormat.MAX_CHANNELS) { BiquadState() }
    private val bypassed = BooleanArray(1) { true }

    val isBypassed: Boolean get() = bypassed[0]

    fun configure(position: FilterPosition, sampleRateHz: Int) {
        bypassed[0] = position.isBypass
        if (position.isBypass) {
            coefficients.setIdentity()
            return
        }

        val lowPassAmount = position.lowPassAmount
        if (lowPassAmount > 0f) {
            BiquadDesigner.lowPass(
                coefficients,
                sweep(LOW_PASS_START_HZ, LOW_PASS_END_HZ, lowPassAmount),
                sampleRateHz,
                resonance(lowPassAmount),
            )
        } else {
            val highPassAmount = position.highPassAmount
            BiquadDesigner.highPass(
                coefficients,
                sweep(HIGH_PASS_START_HZ, HIGH_PASS_END_HZ, highPassAmount),
                sampleRateHz,
                resonance(highPassAmount),
            )
        }
    }

    fun reset() {
        states.forEach(BiquadState::reset)
    }

    fun process(sample: Float, channel: Int): Float {
        if (bypassed[0]) return sample
        return states[channel].process(sample, coefficients)
    }

    private companion object {
        const val LOW_PASS_START_HZ = 20_000.0
        const val LOW_PASS_END_HZ = 200.0
        const val HIGH_PASS_START_HZ = 20.0
        const val HIGH_PASS_END_HZ = 4_000.0

        const val MIN_Q = 0.707
        const val MAX_Q = 2.0

        /** 対数掃引。t=0 で start、t=1 で end。 */
        fun sweep(startHz: Double, endHz: Double, amount: Float): Double =
            startHz * (endHz / startHz).pow(amount.toDouble())

        /**
         * 掃引の深さに比例してレゾナンスを上げる。これが「掃引している感」を作る。
         * Q=2 は fc 付近で約 +6 dB のピークを持つため、ヘッドルーム推定に必ず算入する。
         */
        fun resonance(amount: Float): Double = MIN_Q + (MAX_Q - MIN_Q) * amount
    }
}
