package com.mixednuts.nutplayer.playback.effect

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * ByteBuffer と FloatArray の相互変換。
 *
 * `java.nio` にしか依存しないので端末なしでテストできる。
 * media3 の型に触れるのは [NutEffectAudioProcessor] だけに閉じ込める（docs/06 §7.4）。
 */
object PcmCodec {

    const val BYTES_PER_INT16: Int = 2
    const val BYTES_PER_FLOAT: Int = 4

    /** int16 の負側は -32768 まであるので、正規化の除数を側で変える。 */
    private const val INT16_POSITIVE_SCALE = 32_767f
    private const val INT16_NEGATIVE_SCALE = 32_768f

    fun readInt16(source: ByteBuffer, destination: FloatArray, sampleCount: Int) {
        source.order(ByteOrder.LITTLE_ENDIAN)
        repeat(sampleCount) { index ->
            val raw = source.short.toInt()
            destination[index] = if (raw < 0) {
                raw / INT16_NEGATIVE_SCALE
            } else {
                raw / INT16_POSITIVE_SCALE
            }
        }
    }

    fun writeInt16(source: FloatArray, destination: ByteBuffer, sampleCount: Int) {
        destination.order(ByteOrder.LITTLE_ENDIAN)
        repeat(sampleCount) { index ->
            val value = source[index]
            val scaled = if (value < 0f) {
                value * INT16_NEGATIVE_SCALE
            } else {
                value * INT16_POSITIVE_SCALE
            }
            destination.putShort(scaled.coerceIn(-32_768f, 32_767f).toInt().toShort())
        }
    }

    fun readFloat(source: ByteBuffer, destination: FloatArray, sampleCount: Int) {
        source.order(ByteOrder.LITTLE_ENDIAN)
        repeat(sampleCount) { index ->
            destination[index] = source.float
        }
    }

    fun writeFloat(source: FloatArray, destination: ByteBuffer, sampleCount: Int) {
        destination.order(ByteOrder.LITTLE_ENDIAN)
        repeat(sampleCount) { index ->
            destination.putFloat(source[index])
        }
    }
}
