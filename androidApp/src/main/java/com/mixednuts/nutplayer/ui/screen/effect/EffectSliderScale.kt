package com.mixednuts.nutplayer.ui.screen.effect

import com.mixednuts.nutplayer.domain.audio.EffectIntensity
import com.mixednuts.nutplayer.domain.audio.FilterPosition
import com.mixednuts.nutplayer.domain.audio.GainDb
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * スライダー位置とドメイン値の変換、および表示文字列。
 *
 * 副作用が無いのでユニットテストできる。Composable の中に計算を書かない。
 */
object EffectSliderScale {

    /** これ以内は中央にスナップする。指で 0 dB ぴったりを出すのは難しい。 */
    private const val EQ_SNAP_DB = 0.5f
    private const val FILTER_SNAP = 0.05f

    fun snapGainDb(decibels: Float): Float =
        if (abs(decibels) <= EQ_SNAP_DB) 0f else decibels

    fun snapFilter(value: Float): Float =
        if (abs(value) <= FILTER_SNAP) 0f else value

    fun formatGain(gain: GainDb): String {
        val value = gain.decibels
        val sign = if (value > 0f) "+" else ""
        return "$sign${"%.1f".format(value)} dB"
    }

    fun formatIntensity(intensity: EffectIntensity): String = when {
        intensity.isZero -> "0%（バイパス）"
        else -> "${(intensity.value * 100).roundToInt()}%"
    }

    fun formatDepth(value: Float): String = "${(value * 100).roundToInt()}%"

    /**
     * Filter の現在値。カットオフは DSP と同じ対数掃引で求める
     * （docs/07-audio-dsp.md §5）。
     */
    fun formatFilter(position: FilterPosition): String = when {
        position.isBypass -> "バイパス"
        position.lowPassAmount > 0f ->
            "LPF " + formatHz(sweep(LOW_PASS_START_HZ, LOW_PASS_END_HZ, position.lowPassAmount))
        else ->
            "HPF " + formatHz(sweep(HIGH_PASS_START_HZ, HIGH_PASS_END_HZ, position.highPassAmount))
    }

    private fun formatHz(hz: Double): String =
        if (hz >= 1_000) "${"%.1f".format(hz / 1_000)} kHz" else "${hz.roundToInt()} Hz"

    private fun sweep(startHz: Double, endHz: Double, amount: Float): Double =
        startHz * (endHz / startHz).pow(amount.toDouble())

    private const val LOW_PASS_START_HZ = 20_000.0
    private const val LOW_PASS_END_HZ = 200.0
    private const val HIGH_PASS_START_HZ = 20.0
    private const val HIGH_PASS_END_HZ = 4_000.0
}
