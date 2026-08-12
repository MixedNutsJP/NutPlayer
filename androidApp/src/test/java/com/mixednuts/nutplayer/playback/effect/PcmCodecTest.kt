package com.mixednuts.nutplayer.playback.effect

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PcmCodecTest {

    @Test
    fun `int16 の全値が往復で恒等になる`() {
        val values = (Short.MIN_VALUE.toInt()..Short.MAX_VALUE.toInt()).map { it.toShort() }
        val source = ByteBuffer.allocate(values.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        values.forEach(source::putShort)
        source.flip()

        val floats = FloatArray(values.size)
        PcmCodec.readInt16(source, floats, values.size)

        val destination = ByteBuffer.allocate(values.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        PcmCodec.writeInt16(floats, destination, values.size)
        destination.flip()

        values.forEach { expected ->
            assertEquals("int16 の往復が壊れた", expected, destination.short)
        }
    }

    @Test
    fun `int16 の端が正しく正規化される`() {
        val source = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN)
        source.putShort(Short.MIN_VALUE)
        source.putShort(0)
        source.putShort(Short.MAX_VALUE)
        source.flip()

        val floats = FloatArray(3)
        PcmCodec.readInt16(source, floats, 3)

        // 負側は -32768、正側は 32767 で割る。非対称の扱いをここで固定する。
        assertEquals(-1f, floats[0], 1e-7f)
        assertEquals(0f, floats[1], 1e-7f)
        assertEquals(1f, floats[2], 1e-4f)
    }

    @Test
    fun `float の往復が恒等になる`() {
        val values = floatArrayOf(-1f, -0.5f, 0f, 0.123456f, 1f)
        val source = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        values.forEach(source::putFloat)
        source.flip()

        val floats = FloatArray(values.size)
        PcmCodec.readFloat(source, floats, values.size)

        values.indices.forEach { index ->
            assertEquals(values[index], floats[index], 0f)
        }
    }

    @Test
    fun `インタリーブの並びが保たれる`() {
        // 6ch の1フレーム。チャンネル順が入れ替わらないこと。
        val expected = shortArrayOf(1, 2, 3, 4, 5, 6)
        val source = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
        expected.forEach(source::putShort)
        source.flip()

        val floats = FloatArray(6)
        PcmCodec.readInt16(source, floats, 6)

        val destination = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
        PcmCodec.writeInt16(floats, destination, 6)
        destination.flip()

        expected.forEach { assertEquals(it, destination.short) }
    }
}
