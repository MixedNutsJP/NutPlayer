package com.mixednuts.nutplayer.domain.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [ServerUrlInput] の検証（docs/adr/0056）。
 *
 * 見たいのは**Android と Windows で同じ規則が効くこと**。
 * 判定をどちらかの画面へ戻すと、この試験が守れなくなる。
 */
class ServerUrlInputTest {

    @Test
    fun `末尾のスラッシュと前後の空白を落とす`() {
        assertEquals("https://example.test", accepted("  https://example.test/  "))
    }

    @Test
    fun `スラッシュが複数付いていても落とす`() {
        assertEquals("https://example.test", accepted("https://example.test///"))
    }

    @Test
    fun `途中のパスは残す`() {
        assertEquals("https://example.test/nut", accepted("https://example.test/nut/"))
    }

    @Test
    fun `空は断る`() {
        assertEquals("URL を入力してください。", rejected("   "))
    }

    @Test
    fun `スキームが無ければ断る`() {
        assertEquals(
            "http:// または https:// で始まる URL を入力してください。",
            rejected("example.test"),
        )
    }

    @Test
    fun `ホスト名が無ければ断る`() {
        assertEquals("ホスト名が入力されていません。", rejected("https://"))
        assertEquals("ホスト名が入力されていません。", rejected("http://"))
    }

    @Test
    fun `スキームの二重スラッシュは落とさない`() {
        // `trimEnd('/')` をそのまま掛けると `https:` になり、
        // 「スキームが無い」と断ってしまう。
        assertEquals("ホスト名が入力されていません。", rejected("https:///"))
    }

    @Test
    fun `ホスト名が1文字でも受け付ける`() {
        assertEquals("http://a", accepted("http://a"))
    }

    @Test
    fun `http も受け付ける`() {
        // 自宅 LAN で平文のまま立てている場合がある。**弾かない。**
        assertEquals("http://192.168.1.2:8080", accepted("http://192.168.1.2:8080"))
    }

    private fun accepted(raw: String): String {
        val check = ServerUrlInput(raw).check()
        assertTrue("受け付けられるはず: $check", check is ServerUrlCheck.Accepted)
        return (check as ServerUrlCheck.Accepted).url
    }

    private fun rejected(raw: String): String {
        val check = ServerUrlInput(raw).check()
        assertTrue("断られるはず: $check", check is ServerUrlCheck.Rejected)
        return (check as ServerUrlCheck.Rejected).reason
    }
}
