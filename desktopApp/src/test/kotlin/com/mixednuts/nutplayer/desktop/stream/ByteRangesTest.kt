package com.mixednuts.nutplayer.desktop.stream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [ByteRanges] の検証（docs/adr/0043）。
 *
 * ここを間違えると**穴を音として鳴らす**。区間の畳み込みと、
 * 「どこまで連続して読めるか」の境目だけを見る。
 */
class ByteRangesTest {

    @Test
    fun `落としていない位置は読めない`() {
        val ranges = ByteRanges()

        assertEquals(0L, ranges.availableFrom(0L))
    }

    @Test
    fun `前から詰めていくと1つの区間に畳まれる`() {
        val ranges = ByteRanges()

        ranges.add(0L, 100L)
        ranges.add(100L, 250L)

        assertEquals(listOf(ByteRanges.Span(0L, 250L)), ranges.snapshot)
        assertEquals(250L, ranges.availableFrom(0L))
        assertEquals(50L, ranges.availableFrom(200L))
    }

    @Test
    fun `重なって届いても数え直さない`() {
        val ranges = ByteRanges()

        ranges.add(0L, 100L)
        ranges.add(50L, 120L)

        assertEquals(listOf(ByteRanges.Span(0L, 120L)), ranges.snapshot)
    }

    @Test
    fun `内側に収まる区間を足しても縮まない`() {
        val ranges = ByteRanges()

        ranges.add(0L, 200L)
        ranges.add(50L, 100L)

        assertEquals(listOf(ByteRanges.Span(0L, 200L)), ranges.snapshot)
    }

    @Test
    fun `飛んで落とすと穴が残る`() {
        val ranges = ByteRanges()

        ranges.add(0L, 100L)
        ranges.add(500L, 600L)

        assertEquals(
            listOf(ByteRanges.Span(0L, 100L), ByteRanges.Span(500L, 600L)),
            ranges.snapshot,
        )
        // 穴の手前で止める。またいで数えると穴を読ませることになる。
        assertEquals(100L, ranges.availableFrom(0L))
        assertEquals(0L, ranges.availableFrom(100L))
        assertEquals(100L, ranges.availableFrom(500L))
    }

    @Test
    fun `穴が埋まれば1つに戻る`() {
        val ranges = ByteRanges()

        ranges.add(0L, 100L)
        ranges.add(500L, 600L)
        ranges.add(100L, 500L)

        assertEquals(listOf(ByteRanges.Span(0L, 600L)), ranges.snapshot)
        assertEquals(600L, ranges.availableFrom(0L))
    }

    @Test
    fun `最初の穴の位置を返す`() {
        val ranges = ByteRanges()

        // 何も無ければ先頭。
        assertEquals(0L, ranges.firstGap(600L))

        ranges.add(500L, 600L)
        // 先頭が欠けているなら、末尾が揃っていても先頭を指す。
        assertEquals(0L, ranges.firstGap(600L))

        ranges.add(0L, 100L)
        assertEquals(100L, ranges.firstGap(600L))
    }

    @Test
    fun `揃ったことが分かる`() {
        val ranges = ByteRanges()

        ranges.add(0L, 600L)

        assertTrue(ranges.isComplete(600L))
        assertEquals(-1L, ranges.firstGap(600L))
        // 全体がもっと大きければ揃っていない。
        assertFalse(ranges.isComplete(601L))
    }

    @Test
    fun `長さ0の追加は何もしない`() {
        val ranges = ByteRanges()

        ranges.add(10L, 10L)

        assertEquals(emptyList<ByteRanges.Span>(), ranges.snapshot)
    }
}
