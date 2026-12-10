package com.mixednuts.nutplayer.deeplink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 招待リンクが名乗った接続先の検査（docs/adr/0028）。
 *
 * **ここが唯一の関門**。外から来た文字列がそのまま接続先になると、
 * 細工したリンクで利用者を別のサーバへ向けられる。
 * 通す条件と弾く条件を回帰テストで固定する。
 */
class HandoffServerUrlTest {

    @Test
    fun `https のホストを通す`() {
        val url = HandoffServerUrl.of("https://music.example.invalid")

        assertEquals("https://music.example.invalid", url?.value)
        assertEquals("music.example.invalid", url?.host)
    }

    @Test
    fun `末尾のスラッシュを落とす`() {
        assertEquals(
            "https://example.test",
            HandoffServerUrl.of("https://example.test/")?.value,
        )
    }

    @Test
    fun `ポートを残す`() {
        val url = HandoffServerUrl.of("https://example.test:8443")

        assertEquals("https://example.test:8443", url?.value)
        assertEquals("example.test", url?.host)
    }

    /** `ServerUrlRewriter` が接頭辞として扱えるので、パスは残してよい。 */
    @Test
    fun `パスを残す`() {
        assertEquals(
            "https://example.test/nutstream",
            HandoffServerUrl.of("https://example.test/nutstream/")?.value,
        )
    }

    @Test
    fun `http を弾く`() {
        assertNull(HandoffServerUrl.of("http://example.test"))
    }

    /**
     * **表示は `nutstream…` に見えて、実際の宛先は `evil.example`。**
     * 狙って混同させられる形なので必ず弾く。
     */
    @Test
    fun `資格情報つきを弾く`() {
        assertNull(HandoffServerUrl.of("https://music.example.invalid@evil.example"))
        assertNull(HandoffServerUrl.of("https://user:pass@evil.example"))
    }

    @Test
    fun `クエリやフラグメントつきを弾く`() {
        assertNull(HandoffServerUrl.of("https://example.test?a=b"))
        assertNull(HandoffServerUrl.of("https://example.test#x"))
    }

    @Test
    fun `ホストが無いものを弾く`() {
        assertNull(HandoffServerUrl.of("https://"))
        assertNull(HandoffServerUrl.of("https:///path"))
    }

    @Test
    fun `他のスキームを弾く`() {
        assertNull(HandoffServerUrl.of("ftp://example.test"))
        assertNull(HandoffServerUrl.of("file:///etc/passwd"))
        assertNull(HandoffServerUrl.of("javascript:alert(1)"))
        assertNull(HandoffServerUrl.of("nutplayer://login"))
    }

    @Test
    fun `空や壊れた入力を弾く`() {
        assertNull(HandoffServerUrl.of(null))
        assertNull(HandoffServerUrl.of(""))
        assertNull(HandoffServerUrl.of("   "))
        assertNull(HandoffServerUrl.of("::::"))
        assertNull(HandoffServerUrl.of("https://exa mple.test"))
    }

    /** スキームは大小を区別しない（RFC 3986）。 */
    @Test
    fun `スキームの大小を区別しない`() {
        assertEquals(
            "https://example.test",
            HandoffServerUrl.of("HTTPS://example.test")?.value,
        )
    }

    @Test
    fun `前後の空白を落とす`() {
        assertEquals(
            "https://example.test",
            HandoffServerUrl.of("  https://example.test  ")?.value,
        )
    }

    @Test
    fun `同じ値なら等しい`() {
        assertEquals(
            HandoffServerUrl.of("https://example.test/"),
            HandoffServerUrl.of("https://example.test"),
        )
    }
}
