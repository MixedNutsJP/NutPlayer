package com.mixednuts.nutplayer.dsp

import kotlin.math.floor

/**
 * 小数遅延の読み出しができるリングバッファ。CHORUS と FLANGER が使う。
 *
 * バッファは**最大構成で構築時に1度だけ確保**する。サンプリングレートが変わっても
 * 作り直さない（docs/06 §7.2）。40 ms × 192 kHz × 8ch × 4B ≒ 246 KB。
 */
class DelayLine(maxDelayMillis: Double) {

    private val buffer = FloatArray(capacityFor(maxDelayMillis))

    // 書き込み位置。サンプル毎に進む（docs/06 §7.1）。
    private val writeIndex = IntArray(1)

    fun clear() {
        buffer.fill(0f)
        writeIndex[0] = 0
    }

    fun write(sample: Float) {
        buffer[writeIndex[0]] = sample
        writeIndex[0] = (writeIndex[0] + 1) % buffer.size
    }

    /**
     * [delaySamples] だけ過去の値を線形補間で読む。
     * 変調で遅延量が連続的に動くため、整数だけでは階段状のノイズが出る。
     */
    fun read(delaySamples: Double): Float {
        val clamped = delaySamples.coerceIn(1.0, (buffer.size - 2).toDouble())
        val readPosition = writeIndex[0] - clamped
        val wrapped = if (readPosition < 0) readPosition + buffer.size else readPosition

        val base = floor(wrapped).toInt()
        val fraction = (wrapped - base).toFloat()
        val next = (base + 1) % buffer.size

        return buffer[base] * (1f - fraction) + buffer[next] * fraction
    }

    private companion object {
        fun capacityFor(maxDelayMillis: Double): Int =
            (maxDelayMillis / 1000.0 * EffectFormat.MAX_SAMPLE_RATE).toInt() + 4
    }
}

/**
 * チャンネルごとに遅延線を持つ束ね。状態を共有すると左右が混ざる（docs/07 §8）。
 *
 * [channelCount] を絞れるのは、**時間・空間系の遅延線が大きい**ため
 * （docs/07-audio-dsp.md §10）。ECHO の 1.5 秒を 8ch ぶん取ると
 * 192 kHz で 9.2 MB になる。既定は [EffectFormat.MAX_CHANNELS] のまま。
 */
class MultiChannelDelay(
    maxDelayMillis: Double,
    private val channelCount: Int = EffectFormat.MAX_CHANNELS,
) {
    private val lines = Array(channelCount) { DelayLine(maxDelayMillis) }

    /** このチャンネルを扱えるか。**扱えないなら素通しにする**（一部だけ掛けない）。 */
    fun covers(channel: Int): Boolean = channel < channelCount

    fun clear() {
        lines.forEach(DelayLine::clear)
    }

    fun write(channel: Int, sample: Float) {
        if (!covers(channel)) return
        lines[channel].write(sample)
    }

    fun read(channel: Int, delaySamples: Double): Float =
        if (covers(channel)) lines[channel].read(delaySamples) else 0f
}
