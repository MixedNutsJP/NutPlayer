package com.mixednuts.nutplayer.playback.effect.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * 低周波発振器。位相は Double で累積する（10分回しても誤差が問題にならない）。
 *
 * 位相増分はサンプリングレートに依存するため、レート変更時に再計算が要る
 * （docs/07-audio-dsp.md §8）。
 */
class Lfo {

    // フレーム毎に進む。オーディオスレッド専有（docs/06 §7.1）。
    private val phase = DoubleArray(1)
    private val increment = DoubleArray(1)

    fun configure(frequencyHz: Double, sampleRateHz: Int) {
        increment[0] = 2.0 * PI * frequencyHz / sampleRateHz
    }

    fun reset() {
        phase[0] = 0.0
    }

    /** 位相を1フレーム進める。チャンネルごとには呼ばない。 */
    fun advance() {
        val next = phase[0] + increment[0]
        // 2π で折り返す。剰余ではなく減算にして、位相の連続性を壊さない。
        phase[0] = if (next >= TWO_PI) next - TWO_PI else next
    }

    /** -1..+1 の正弦。チャンネル位相差は [phaseOffsetRadians] で与える。 */
    fun sine(phaseOffsetRadians: Double = 0.0): Double = sin(phase[0] + phaseOffsetRadians)

    /**
     * 0..1 の三角波。GARGLE で使う。
     * 矩形波はエッジで広帯域のクリックを出すため採らない（docs/07 §7.5）。
     */
    fun triangle(): Double {
        val normalized = phase[0] / TWO_PI
        // 位相 0 で 0、0.5 で 1、1 で 0 に戻る。
        return 1.0 - abs(2.0 * normalized - 1.0)
    }

    private companion object {
        const val TWO_PI = 2.0 * PI
    }
}
