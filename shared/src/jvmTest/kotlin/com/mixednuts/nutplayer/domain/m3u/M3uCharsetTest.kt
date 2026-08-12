package com.mixednuts.nutplayer.domain.m3u

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

/**
 * 書き出しは UTF-8 BOM 付き（FiiO が BOM 無しの .m3u8 を読まないため）。
 * 読み込みは BOM → UTF-8 → Shift_JIS の順（docs/08 §3）。
 */
class M3uCharsetTest {

    private val charset = M3uCharset()
    private val japanese = "#EXTM3U\n欅坂46/ひらがなけやき.flac\nμ's/僕らは今のなかで.flac"

    @Test
    fun `書き出しに BOM が付く`() {
        val bytes = charset.encode("a")

        assertArrayEquals(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()), bytes.take(3).toByteArray())
    }

    @Test
    fun `BOM 付き UTF-8 を読む`() {
        assertEquals(japanese, charset.decode(charset.encode(japanese)))
    }

    @Test
    fun `BOM 無し UTF-8 を読む`() {
        assertEquals(japanese, charset.decode(japanese.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun `Shift_JIS を読む`() {
        // 古い .m3u が日本語環境で Shift_JIS のことがある。
        val sjis = "#EXTM3U\n欅坂46/ひらがなけやき.flac"
        val bytes = sjis.toByteArray(Charset.forName("Shift_JIS"))

        assertEquals(sjis, charset.decode(bytes))
    }

    @Test
    fun `BOM が本文に残らない`() {
        val decoded = charset.decode(charset.encode("#EXTM3U"))

        assertTrue("BOM が本文に混ざった: ${decoded.toCharArray().toList()}", decoded.startsWith("#"))
    }

    @Test
    fun `ASCII だけなら UTF-8 として読む`() {
        val ascii = "#EXTM3U\na.flac\nb.flac"

        assertEquals(ascii, charset.decode(ascii.toByteArray(Charsets.US_ASCII)))
    }

    @Test
    fun `空でも落ちない`() {
        assertEquals("", charset.decode(ByteArray(0)))
    }

    @Test
    fun `μ が Shift_JIS 経路で壊れない`() {
        // μ's は Shift_JIS にも存在するが、判定を誤ると化ける。
        // UTF-8 として妥当なので UTF-8 で読まれること。
        val text = "ラブライブ/μ's/僕らは今のなかで.flac"

        assertEquals(text, charset.decode(text.toByteArray(Charsets.UTF_8)))
    }
}
