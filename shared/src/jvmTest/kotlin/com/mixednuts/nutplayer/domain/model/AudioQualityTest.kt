package com.mixednuts.nutplayer.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ハイレゾ判定の境界。
 *
 * 実ライブラリの内訳（96/24 が 230曲、48/24 が 67曲、44.1/24 が 32曲、88.2/24 が 1曲、
 * 合計 330曲 = 16%）と一致する定義であることを固定する。
 */
class AudioQualityTest {

    private fun quality(sampleRateHz: Int, bitDepth: Int?): AudioQuality = AudioQuality(
        codec = if (bitDepth == null) AudioCodec.MP3 else AudioCodec.FLAC,
        sampleRateHz = sampleRateHz,
        bitDepth = bitDepth,
        channels = 2,
        bitrateKbps = null,
    )

    @Test
    fun `CD品質はハイレゾではない`() {
        assertFalse(quality(44_100, 16).isHighResolution)
    }

    @Test
    fun `48kHz 16bit はハイレゾではない`() {
        assertFalse(quality(48_000, 16).isHighResolution)
    }

    @Test
    fun `24bit はサンプリング周波数に関わらずハイレゾ`() {
        assertTrue(quality(44_100, 24).isHighResolution)
        assertTrue(quality(48_000, 24).isHighResolution)
    }

    @Test
    fun `48kHz超はビット深度に関わらずハイレゾ`() {
        assertTrue(quality(88_200, 24).isHighResolution)
        assertTrue(quality(96_000, 24).isHighResolution)
        assertTrue(quality(96_000, 16).isHighResolution)
    }

    @Test
    fun `ビット深度不明のMP3は16bit相当として扱う`() {
        assertFalse(quality(44_100, null).isHighResolution)
        // サンプリング周波数が高ければ HR と判定される。
        assertTrue(quality(96_000, null).isHighResolution)
    }
}
