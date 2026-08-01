package com.mixednuts.nutplayer.playback.effect.dsp

import com.mixednuts.nutplayer.domain.audio.EqualizerSettings

/**
 * IIDX の4バンド EQ（docs/07-audio-dsp.md §4）。
 *
 * 中心周波数と Q は設計定数であってユーザーが選ぶ値ではないため、ここに持つ。
 * 端の2つを shelf にしているのは、peaking だとキックの基音より下や
 * 空気感の帯域を上げられないため。
 */
class EqualizerStage {

    /** 係数はチャンネル間で共有できる。状態だけがチャンネル別（docs/07 §8）。 */
    private val coefficients = Array(BAND_COUNT) { BiquadCoefficients() }

    private val states = Array(BAND_COUNT) {
        Array(EffectFormat.MAX_CHANNELS) { BiquadState() }
    }

    /** バイパス判定用。全バンドが 0 dB なら演算そのものを飛ばす。 */
    private val bypassed = BooleanArray(1) { true }

    val isBypassed: Boolean get() = bypassed[0]

    fun configure(settings: EqualizerSettings, sampleRateHz: Int) {
        bypassed[0] = settings.isFlat

        BiquadDesigner.lowShelf(
            coefficients[LOW], LOW_HZ, sampleRateHz, SHELF_SLOPE, settings.low.decibels.toDouble(),
        )
        BiquadDesigner.peaking(
            coefficients[LOW_MID], LOW_MID_HZ, sampleRateHz, PEAK_Q,
            settings.lowMid.decibels.toDouble(),
        )
        BiquadDesigner.peaking(
            coefficients[HI_MID], HI_MID_HZ, sampleRateHz, PEAK_Q,
            settings.hiMid.decibels.toDouble(),
        )
        BiquadDesigner.highShelf(
            coefficients[HI], HI_HZ, sampleRateHz, SHELF_SLOPE, settings.hi.decibels.toDouble(),
        )
    }

    fun reset() {
        states.forEach { perChannel -> perChannel.forEach(BiquadState::reset) }
    }

    /**
     * バンド数は設計定数なので展開して書く。ループ変数を持たずに済み、
     * 境界チェックも消えるためオーディオスレッド上では有利。
     */
    fun process(sample: Float, channel: Int): Float {
        if (bypassed[0]) return sample
        val afterLow = states[LOW][channel].process(sample, coefficients[LOW])
        val afterLowMid = states[LOW_MID][channel].process(afterLow, coefficients[LOW_MID])
        val afterHiMid = states[HI_MID][channel].process(afterLowMid, coefficients[HI_MID])
        return states[HI][channel].process(afterHiMid, coefficients[HI])
    }

    private companion object {
        const val BAND_COUNT = 4
        const val LOW = 0
        const val LOW_MID = 1
        const val HI_MID = 2
        const val HI = 3

        /** 端は shelf。peaking だと最低域・最高域を持ち上げられない。 */
        const val LOW_HZ = 100.0
        const val LOW_MID_HZ = 400.0
        const val HI_MID_HZ = 2_000.0
        const val HI_HZ = 6_000.0

        /**
         * Q=0.7 は -3 dB 帯域で約1.9オクターブ。4バンドで隙間が空かない幅。
         * 1.4（1オクターブ）だと外科手術的な効きになる。
         */
        const val PEAK_Q = 0.7

        /** 1.0 ちょうどより僅かに緩めて、極端なゲインでのリンギングを避ける。 */
        const val SHELF_SLOPE = 0.9
    }
}
