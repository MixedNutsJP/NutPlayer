package com.mixednuts.nutplayer.deeplink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 招待リンクの解析。
 *
 * 値は**外から来る**（ブラウザが組み立てた URI がそのまま届く）。
 * 壊れた入力で例外を投げると、リンクを踏んだだけでアプリが落ちる。
 * 「不正なら null を返して何もしない」を回帰テストで固定する。
 */
class HandoffLinkParserTest {

    @Test
    fun `正しいリンクからコードを取り出す`() {
        val code = code("nutplayer://login?code=abc123")

        assertEquals("abc123", code?.value)
    }

    @Test
    fun `スキームが違えば無視する`() {
        assertNull(code("https://login?code=abc123"))
        assertNull(code("nutstream://login?code=abc123"))
    }

    @Test
    fun `ホストが違えば無視する`() {
        assertNull(code("nutplayer://logout?code=abc123"))
        assertNull(code("nutplayer://player?code=abc123"))
    }

    @Test
    fun `code が無ければ無視する`() {
        assertNull(code("nutplayer://login"))
        assertNull(code("nutplayer://login?token=abc123"))
    }

    @Test
    fun `code が空や空白だけなら無視する`() {
        assertNull(code("nutplayer://login?code="))
        assertNull(code("nutplayer://login?code=%20%20"))
    }

    @Test
    fun `他のパラメータが混ざっていても取り出せる`() {
        val code = code("nutplayer://login?from=invite&code=abc123&v=2")

        assertEquals("abc123", code?.value)
    }

    /**
     * `URI.getQuery()` はクエリ全体を復号して返すため、それを `&` で割ると
     * 符号化された区切り文字で切り違える。生のクエリを先に割ることを固定する。
     */
    @Test
    fun `値に符号化された区切り文字が入っていても切り違えない`() {
        val code = code("nutplayer://login?code=a%26b%3Dc")

        assertEquals("a&b=c", code?.value)
    }

    @Test
    fun `パーセント符号を復号する`() {
        val code = code("nutplayer://login?code=%E3%81%82")

        assertEquals("あ", code?.value)
    }

    @Test
    fun `壊れた入力で例外を投げない`() {
        assertNull(code(null))
        assertNull(code(""))
        assertNull(code("   "))
        assertNull(code("nutplayer://login?code=%zz"))
        assertNull(code("::::"))
        assertNull(code("nutplayer://lo gin?code=abc"))
    }

    /** スキームは大小を区別しない（RFC 3986）。ブラウザ側の実装差で落とさない。 */
    @Test
    fun `スキームとホストの大小を区別しない`() {
        val code = code("NutPlayer://LOGIN?code=abc123")

        assertEquals("abc123", code?.value)
    }

    // ------------------------------------------------ server（docs/adr/0028）

    @Test
    fun `符号化された server を取り出す`() {
        val link = HandoffLinkParser.parse(
            "nutplayer://login?code=abc123&server=https%3A%2F%2Fmusic.example.invalid",
        )

        assertEquals("abc123", link?.code?.value)
        assertEquals("https://music.example.invalid", link?.server?.value)
        assertEquals("music.example.invalid", link?.server?.host)
    }

    /** 古い招待リンクには server が入っていない。**そこを弾くと従来の経路が死ぬ。** */
    @Test
    fun `server が無くてもコードは取り出せる`() {
        val link = HandoffLinkParser.parse("nutplayer://login?code=abc123")

        assertEquals("abc123", link?.code?.value)
        assertNull(link?.server)
    }

    /** 接続先が使えなくても、手で設定する経路に落ちるだけ。リンクごと捨てない。 */
    @Test
    fun `server が不正でもコードは取り出せる`() {
        val link = HandoffLinkParser.parse(
            "nutplayer://login?code=abc123&server=http%3A%2F%2Fevil.example",
        )

        assertEquals("abc123", link?.code?.value)
        assertNull(link?.server)
    }

    @Test
    fun `順序は問わない`() {
        val link = HandoffLinkParser.parse(
            "nutplayer://login?server=https%3A%2F%2Fexample.test&code=abc123",
        )

        assertEquals("abc123", link?.code?.value)
        assertEquals("https://example.test", link?.server?.value)
    }

    private fun code(uri: String?) = HandoffLinkParser.parse(uri)?.code
}
