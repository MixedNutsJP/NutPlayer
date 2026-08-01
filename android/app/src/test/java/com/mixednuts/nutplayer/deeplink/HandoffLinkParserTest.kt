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
        val code = HandoffLinkParser.codeFrom("nutplayer://login?code=abc123")

        assertEquals("abc123", code?.value)
    }

    @Test
    fun `スキームが違えば無視する`() {
        assertNull(HandoffLinkParser.codeFrom("https://login?code=abc123"))
        assertNull(HandoffLinkParser.codeFrom("nutstream://login?code=abc123"))
    }

    @Test
    fun `ホストが違えば無視する`() {
        assertNull(HandoffLinkParser.codeFrom("nutplayer://logout?code=abc123"))
        assertNull(HandoffLinkParser.codeFrom("nutplayer://player?code=abc123"))
    }

    @Test
    fun `code が無ければ無視する`() {
        assertNull(HandoffLinkParser.codeFrom("nutplayer://login"))
        assertNull(HandoffLinkParser.codeFrom("nutplayer://login?token=abc123"))
    }

    @Test
    fun `code が空や空白だけなら無視する`() {
        assertNull(HandoffLinkParser.codeFrom("nutplayer://login?code="))
        assertNull(HandoffLinkParser.codeFrom("nutplayer://login?code=%20%20"))
    }

    @Test
    fun `他のパラメータが混ざっていても取り出せる`() {
        val code = HandoffLinkParser.codeFrom("nutplayer://login?from=invite&code=abc123&v=2")

        assertEquals("abc123", code?.value)
    }

    /**
     * `URI.getQuery()` はクエリ全体を復号して返すため、それを `&` で割ると
     * 符号化された区切り文字で切り違える。生のクエリを先に割ることを固定する。
     */
    @Test
    fun `値に符号化された区切り文字が入っていても切り違えない`() {
        val code = HandoffLinkParser.codeFrom("nutplayer://login?code=a%26b%3Dc")

        assertEquals("a&b=c", code?.value)
    }

    @Test
    fun `パーセント符号を復号する`() {
        val code = HandoffLinkParser.codeFrom("nutplayer://login?code=%E3%81%82")

        assertEquals("あ", code?.value)
    }

    @Test
    fun `壊れた入力で例外を投げない`() {
        assertNull(HandoffLinkParser.codeFrom(null))
        assertNull(HandoffLinkParser.codeFrom(""))
        assertNull(HandoffLinkParser.codeFrom("   "))
        assertNull(HandoffLinkParser.codeFrom("nutplayer://login?code=%zz"))
        assertNull(HandoffLinkParser.codeFrom("::::"))
        assertNull(HandoffLinkParser.codeFrom("nutplayer://lo gin?code=abc"))
    }

    /** スキームは大小を区別しない（RFC 3986）。ブラウザ側の実装差で落とさない。 */
    @Test
    fun `スキームとホストの大小を区別しない`() {
        val code = HandoffLinkParser.codeFrom("NutPlayer://LOGIN?code=abc123")

        assertEquals("abc123", code?.value)
    }
}
