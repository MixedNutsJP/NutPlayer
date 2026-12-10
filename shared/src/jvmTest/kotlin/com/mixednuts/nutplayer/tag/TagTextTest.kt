package com.mixednuts.nutplayer.tag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.charset.Charset

/**
 * タグの文字コード判定（docs/adr/0070 決定7）。
 *
 * **このプロジェクトは一度踏んでいる。** `tools/nas_lib.py` が生の
 * VORBIS_COMMENT を手で読んでいるのは、mutagen が CP932 を U+FFFD で
 * 潰したため。同じことを Kotlin 側で繰り返さないことを確かめる。
 */
class TagTextTest {

    private val cp932: Charset = Charset.forName("windows-31j")

    @Test
    fun `UTF-8 はそのまま読める`() {
        assertEquals("ラブライブ", TagText.decode("ラブライブ".toByteArray(Charsets.UTF_8)))
    }

    /** **本題。** UTF-8 として壊れていたら CP932 として読み直す。 */
    @Test
    fun `CP932 で書かれていても読める`() {
        val bytes = "君の知らない物語".toByteArray(cp932)
        assertEquals("君の知らない物語", TagText.decode(bytes))
    }

    /**
     * **U+FFFD を返さない。**
     *
     * `String(bytes, UTF_8)` は黙って置き換えるので、これが通らなくなったら
     * どこかで素の変換に戻っている。
     */
    @Test
    fun `置き換え文字を返さない`() {
        val decoded = TagText.decode("東方Project".toByteArray(cp932))
        assertEquals("東方Project", decoded)
        assertEquals("U+FFFD が混ざっている", -1, decoded?.indexOf('�') ?: -1)
    }

    /** 機種依存文字。`Shift_JIS` では読めず、`windows-31j` でなければ通らない。 */
    @Test
    fun `丸数字やローマ数字も読める`() {
        assertEquals("第Ⅳ章①", TagText.decode("第Ⅳ章①".toByteArray(cp932)))
    }

    /**
     * **順序を変えると落ちる。** CP932 を先に試すと、
     * 多くの UTF-8 がもっともらしい CP932 として読めて化ける。
     */
    @Test
    fun `UTF-8 を CP932 として読んでしまわない`() {
        val utf8 = "初音ミク".toByteArray(Charsets.UTF_8)
        assertEquals("初音ミク", TagText.decode(utf8))
    }

    @Test
    fun `終端の NUL 以降は切る`() {
        val padded = "TITLE".toByteArray(Charsets.UTF_8) + ByteArray(5)
        assertEquals("TITLE", TagText.decode(padded))
    }

    @Test
    fun `空なら空`() {
        assertEquals("", TagText.decode(ByteArray(0)))
    }

    /** どちらでも読めないバイト列は null。**でたらめを返さない。** */
    @Test
    fun `読めなければ null`() {
        // 0x81 は CP932 の先導バイト。後続が無いので CP932 でも落ちる。
        assertNull(TagText.decode(byteArrayOf(0xC3.toByte(), 0x28, 0x81.toByte())))
    }

    @Test
    fun `宣言どおりに読めればそれを使う`() {
        val utf16 = "ふわふわ時間".toByteArray(Charsets.UTF_16)
        assertEquals("ふわふわ時間", TagText.decode(utf16, Charsets.UTF_16))
    }

    /**
     * **宣言を信じ切らない。** ID3v2 は ISO-8859-1 と宣言しておきながら
     * CP932 を書く道具が多い。宣言どおりに読めなければ判定し直す。
     */
    @Test
    fun `宣言が外れていたら判定し直す`() {
        val bytes = "メルト".toByteArray(Charsets.UTF_8)
        assertEquals("メルト", TagText.decode(bytes, Charsets.UTF_16BE))
    }
}
