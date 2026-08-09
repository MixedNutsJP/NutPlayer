package com.mixednuts.nutplayer.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * サーバ契約の3値（docs/04-api-design.md §6）と、保存名からの復元。
 *
 * `parameter` が契約とずれると 400 になり、しかも**再生を試みるまで気づけない**。
 * 綴りを試験で固定する。
 */
class StreamQualityTest {

    @Test
    fun `parameter はサーバ契約の綴りと一致する`() {
        assertEquals("origin", StreamQuality.ORIGIN.parameter)
        assertEquals("middle", StreamQuality.MIDDLE.parameter)
        assertEquals("low", StreamQuality.LOW.parameter)
    }

    @Test
    fun `契約にある値は3つだけ`() {
        assertEquals(3, StreamQuality.entries.size)
    }

    @Test
    fun `保存名から復元できる`() {
        assertEquals(StreamQuality.MIDDLE, StreamQuality.ofNameOr("MIDDLE", StreamQuality.ORIGIN))
    }

    /** 新しい版が保存した値を古い版が読む場合。落とさずに既定へ倒す。 */
    @Test
    fun `未知の名前は渡した既定に落ちる`() {
        assertEquals(StreamQuality.LOW, StreamQuality.ofNameOr("SUPER_HIGH", StreamQuality.LOW))
    }

    @Test
    fun `未設定は渡した既定に落ちる`() {
        assertEquals(StreamQuality.ORIGIN, StreamQuality.ofNameOr(null, StreamQuality.ORIGIN))
    }

    /** 表示に使う `parameter` と保存に使う `name` を取り違えていないこと。 */
    @Test
    fun `小文字の parameter では復元しない`() {
        assertEquals(StreamQuality.ORIGIN, StreamQuality.ofNameOr("middle", StreamQuality.ORIGIN))
    }
}
