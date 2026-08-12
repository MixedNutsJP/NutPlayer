package com.mixednuts.nutplayer.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 接続種別での出し分け（docs/adr/0025）。
 *
 * 端末なしで検証できるよう純粋関数にしてある。**取り違えると
 * モバイルで原音を流して通信量を溶かす**ので、向きを試験で固定する。
 */
class StreamQualityPreferenceTest {

    private val preference = StreamQualityPreference(
        onUnmetered = StreamQuality.ORIGIN,
        onMetered = StreamQuality.LOW,
    )

    @Test
    fun `従量なら従量側を使う`() {
        assertEquals(StreamQuality.LOW, preference.resolve(metered = true))
    }

    @Test
    fun `非従量なら非従量側を使う`() {
        assertEquals(StreamQuality.ORIGIN, preference.resolve(metered = false))
    }

    @Test
    fun `既定は Wi-Fi が原音でモバイルが標準`() {
        assertEquals(StreamQuality.ORIGIN, StreamQualityPreference.Default.resolve(metered = false))
        assertEquals(StreamQuality.MIDDLE, StreamQualityPreference.Default.resolve(metered = true))
    }

    /** 両方に同じ値を入れれば「回線に依らず固定」になる。設定だけで表現できること。 */
    @Test
    fun `両方を同じにすると回線で変わらない`() {
        val fixed = StreamQualityPreference(StreamQuality.MIDDLE, StreamQuality.MIDDLE)
        assertEquals(fixed.resolve(metered = true), fixed.resolve(metered = false))
    }
}
