package com.mixednuts.nutplayer.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * サーバは `128` / `512` / `original` 以外を 422 で弾く（docs/04-api-design.md §5）。
 * 値を変えると実行時まで気付けないため、ここで固定する。
 */
class CoverSizeTest {

    @Test
    fun `クエリ値がサーバの受理値と一致する`() {
        assertEquals("128", CoverSize.THUMBNAIL.parameter)
        assertEquals("512", CoverSize.FULL.parameter)
        assertEquals("original", CoverSize.ORIGINAL.parameter)
    }

    @Test
    fun `サーバが受理する値を過不足なく網羅する`() {
        assertEquals(
            setOf("128", "512", "original"),
            CoverSize.entries.map { it.parameter }.toSet(),
        )
    }
}
