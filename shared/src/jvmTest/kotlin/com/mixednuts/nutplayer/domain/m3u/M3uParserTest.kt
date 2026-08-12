package com.mixednuts.nutplayer.domain.m3u

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 他アプリが書いた M3U も読めることを前提にする。
 * `#EXTM3U` が無くても、`#EXTINF` が無くても、CRLF でも受ける。
 */
class M3uParserTest {

    private val parser = M3uParser()

    @Test
    fun `本アプリが書いた形を読む`() {
        val text = """
            #EXTM3U
            #EXTINF:284,欅坂46 - ひらがなけやき
            #NUTPLAYER:id=1,album_id=3f2a1c9e5b7d4a10
            欅坂46/真っ白なものは汚したくなる/07 ひらがなけやき.flac
        """.trimIndent()

        val entry = parser.parse(text).entries.single()

        assertEquals("欅坂46/真っ白なものは汚したくなる/07 ひらがなけやき.flac", entry.uri)
        assertEquals(284, entry.durationSeconds)
        assertEquals("欅坂46 - ひらがなけやき", entry.displayName)
        assertEquals(NutPlayerHint.Known(1L, "3f2a1c9e5b7d4a10"), entry.hint)
    }

    @Test
    fun `EXTM3U が無くても読む`() {
        val entries = parser.parse("a.flac\nb.flac").entries

        assertEquals(listOf("a.flac", "b.flac"), entries.map { it.uri })
    }

    @Test
    fun `EXTINF が無くても読む`() {
        val entry = parser.parse("#EXTM3U\nMUSIC/a.flac").entries.single()

        assertEquals("MUSIC/a.flac", entry.uri)
        assertNull(entry.durationSeconds)
        assertNull(entry.displayName)
        assertEquals(NutPlayerHint.None, entry.hint)
    }

    @Test
    fun `CRLF でも CR だけでも読む`() {
        assertEquals(2, parser.parse("a.flac\r\nb.flac\r\n").entries.size)
        assertEquals(2, parser.parse("a.flac\rb.flac").entries.size)
    }

    @Test
    fun `空行と前後の空白を無視する`() {
        val entries = parser.parse("\n\n  a.flac  \n\n  b.flac\n\n").entries

        assertEquals(listOf("a.flac", "b.flac"), entries.map { it.uri })
    }

    @Test
    fun `未知のディレクティブを読み飛ばす`() {
        // 他アプリの拡張が混ざっていても落ちないこと。
        val entries = parser.parse("#EXTM3U\n#PLAYLIST:foo\n#EXTGRP:bar\na.flac").entries

        assertEquals(listOf("a.flac"), entries.map { it.uri })
    }

    @Test
    fun `URL も URI 行として扱う`() {
        val entry = parser
            .parse("#EXTM3U\nhttps://example.com/api/v1/stream/1")
            .entries
            .single()

        assertEquals("https://example.com/api/v1/stream/1", entry.uri)
    }

    @Test
    fun `長さ不明の -1 は null にする`() {
        val entry = parser.parse("#EXTINF:-1,不明\na.flac").entries.single()

        assertNull(entry.durationSeconds)
        assertEquals("不明", entry.displayName)
    }

    @Test
    fun `小数の秒を受ける`() {
        val entry = parser.parse("#EXTINF:284.3,曲\na.flac").entries.single()

        assertEquals(284, entry.durationSeconds)
    }

    @Test
    fun `EXTINF がカンマを含む曲名でも後半を全部取る`() {
        val entry = parser.parse("#EXTINF:100,A - B, C, D\na.flac").entries.single()

        assertEquals("A - B, C, D", entry.displayName)
    }

    @Test
    fun `NUTPLAYER の id だけでも album_id だけでも読む`() {
        val onlyId = parser.parse("#NUTPLAYER:id=7\na.flac").entries.single()
        assertEquals(NutPlayerHint.Known(7L, null), onlyId.hint)

        val onlyAlbum = parser.parse("#NUTPLAYER:album_id=abc\na.flac").entries.single()
        assertEquals(NutPlayerHint.Known(null, "abc"), onlyAlbum.hint)
    }

    @Test
    fun `壊れた NUTPLAYER は手掛かり無しとして扱う`() {
        // 落とさない。パスからの照合に進めばよい。
        val entry = parser.parse("#NUTPLAYER:garbage\na.flac").entries.single()

        assertEquals(NutPlayerHint.None, entry.hint)
    }

    @Test
    fun `手掛かりは次の URI 行にだけ紐づく`() {
        val text = """
            #EXTINF:100,一曲目
            #NUTPLAYER:id=1
            a.flac
            b.flac
        """.trimIndent()

        val entries = parser.parse(text).entries

        assertEquals(NutPlayerHint.Known(1L, null), entries[0].hint)
        assertEquals("一曲目", entries[0].displayName)
        // 2曲目に漏れないこと。漏れると別の曲に id が付いて取り違える。
        assertEquals(NutPlayerHint.None, entries[1].hint)
        assertNull(entries[1].displayName)
    }

    @Test
    fun `空文字とディレクティブだけなら空になる`() {
        assertTrue(parser.parse("").entries.isEmpty())
        assertTrue(parser.parse("#EXTM3U\n").entries.isEmpty())
    }
}
