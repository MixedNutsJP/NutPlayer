package com.mixednuts.nutplayer.playback.effect.dsp

import kotlin.math.PI
import kotlin.math.exp

/**
 * ピーク包絡の検波。COMPRESSOR が使う。
 *
 * 時定数はサンプリングレートに依存するため、レート変更時に再計算が要る。
 */
class EnvelopeFollower {

    private val level = FloatArray(1)
    private val attack = FloatArray(1)
    private val release = FloatArray(1)

    fun configure(attackSeconds: Double, releaseSeconds: Double, sampleRateHz: Int) {
        attack[0] = exp(-1.0 / (attackSeconds * sampleRateHz)).toFloat()
        release[0] = exp(-1.0 / (releaseSeconds * sampleRateHz)).toFloat()
    }

    fun reset() {
        level[0] = 0f
    }

    fun follow(magnitude: Float): Float {
        val previous = level[0]
        val alpha = if (magnitude > previous) attack[0] else release[0]
        val next = magnitude + (previous - magnitude) * alpha
        level[0] = next
        return next
    }
}

/**
 * DC 成分の除去。DISTORTION の非対称な出力が直流を持つと、
 * 後段のヘッドルームを無駄に食う（docs/07-audio-dsp.md §7.3）。
 */
class DcBlocker {

    private val previousInput = FloatArray(EffectFormat.MAX_CHANNELS)
    private val previousOutput = FloatArray(EffectFormat.MAX_CHANNELS)
    private val coefficient = FloatArray(1) { 1f }

    fun configure(sampleRateHz: Int) {
        coefficient[0] = (1.0 - 2.0 * PI * CUTOFF_HZ / sampleRateHz).toFloat()
    }

    fun reset() {
        previousInput.fill(0f)
        previousOutput.fill(0f)
    }

    fun process(sample: Float, channel: Int): Float {
        val output = sample - previousInput[channel] + coefficient[0] * previousOutput[channel]
        previousInput[channel] = sample
        previousOutput[channel] = output
        return output
    }

    private companion object {
        const val CUTOFF_HZ = 20.0
    }
}
