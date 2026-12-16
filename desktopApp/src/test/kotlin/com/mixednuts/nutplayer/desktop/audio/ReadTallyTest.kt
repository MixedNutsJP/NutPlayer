package com.mixednuts.nutplayer.desktop.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 鳴り終わりの検算（docs/adr/0081 決定1）。
 *
 * **デバイスの数は一切出てこない。** 出てきたら単位と時点がずれる。
 */
class ReadTallyTest {

    @Test
    fun `最後まで読めたら異常ではない`() {
        val tally = ReadTally(framesRead = 26_169_120L, totalFrames = 26_169_120L, readOrigin = 0L)

        assertFalse(tally.isTooShort())
        assertEquals(100L, tally.percent())
    }

    @Test
    fun `1割しか読めなければ異常`() {
        val tally = ReadTally(framesRead = 456_192L, totalFrames = 26_169_120L, readOrigin = 0L)

        assertTrue(tally.isTooShort())
        assertEquals(1L, tally.percent())
    }

    /**
     * **今回の不具合の回帰試験**（docs/adr/0081）。
     *
     * 0.6 秒 / 96 kHz の音源。デバイスは 9,600 フレームしか鳴らし終えていないが
     * （残り 48,000 はリングバッファの中）、**音源は最後まで読めている。**
     * 以前はこれを異常と呼び、知らせを出したうえでもう一度鳴らしていた。
     */
    @Test
    fun `1秒未満の音源を最後まで読んでも異常にならない`() {
        val tally = ReadTally(framesRead = 57_600L, totalFrames = 57_600L, readOrigin = 0L)

        assertFalse(tally.isTooShort())
    }

    /** デバイス側で測っていたときの値（9,600 / 57,600 = 16%）は、**そもそも入り口が無い。** */
    @Test
    fun `同じ音源でも読めた量が16パーセントなら異常`() {
        val tally = ReadTally(framesRead = 9_600L, totalFrames = 57_600L, readOrigin = 0L)

        assertTrue(tally.isTooShort())
        assertEquals(16L, tally.percent())
    }

    @Test
    fun `シークしてから残りを読み切れば異常ではない`() {
        // 0.5 秒地点から始めて、残り 9,600 フレームを全部読んだ。
        val tally = ReadTally(framesRead = 9_600L, totalFrames = 57_600L, readOrigin = 48_000L)

        assertFalse(tally.isTooShort())
        assertEquals(100L, tally.percent())
    }

    @Test
    fun `シークしてから残りの1割しか読めなければ異常`() {
        val tally = ReadTally(framesRead = 960L, totalFrames = 57_600L, readOrigin = 48_000L)

        assertTrue(tally.isTooShort())
    }

    @Test
    fun `長さの分からない音源は異常と言わない`() {
        val tally = ReadTally(framesRead = 1_024L, totalFrames = 0L, readOrigin = 0L)

        assertFalse(tally.isTooShort())
        assertEquals(0L, tally.percent())
    }

    /** 末尾へシークして1フレームも読めない場合。**残りが無いだけ**で異常ではない。 */
    @Test
    fun `末尾から読み始めたら異常と言わない`() {
        val tally = ReadTally(framesRead = 0L, totalFrames = 57_600L, readOrigin = 57_600L)

        assertFalse(tally.isTooShort())
    }

    @Test
    fun `閾値のちょうどは異常ではない`() {
        val half = ReadTally(framesRead = 50L, totalFrames = 100L, readOrigin = 0L)
        val belowHalf = ReadTally(framesRead = 49L, totalFrames = 100L, readOrigin = 0L)

        assertFalse(half.isTooShort())
        assertTrue(belowHalf.isTooShort())
    }

    @Test
    fun `閾値は0_5のまま`() {
        assertEquals(0.5, ReadTally.SHORT_RATIO, 0.0)
    }

    @Test
    fun `記録に出す形は読めた量と期待と百分率`() {
        val tally = ReadTally(framesRead = 9_600L, totalFrames = 57_600L, readOrigin = 0L)

        assertEquals("9600 / 57600 フレーム（16%）", tally.toString())
    }
}
