package com.mixednuts.nutplayer.remote.interceptor

import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Test

class ServerUrlRewriterTest {

    private val rewriter = ServerUrlRewriter()

    private fun requestTo(url: String): Request = Request.Builder().url(url).build()

    private fun rewrittenUrl(from: String, baseUrl: String): String =
        rewriter.rewrite(requestTo(from), baseUrl).url.toString()

    @Test
    fun `仮ベースへのリクエストを設定先へ移す`() {
        assertEquals(
            "https://music.example.invalid/api/v1/sync?limit=1000",
            rewrittenUrl(
                "http://localhost/api/v1/sync?limit=1000",
                "https://music.example.invalid",
            ),
        )
    }

    @Test
    fun `末尾スラッシュがあってもパスが二重にならない`() {
        assertEquals(
            "https://music.example.invalid/api/v1/auth/me",
            rewrittenUrl("http://localhost/api/v1/auth/me", "https://music.example.invalid/"),
        )
    }

    @Test
    fun `パス接頭辞つきのサーバ URL では接頭辞を前置する`() {
        assertEquals(
            "https://example.test/nutstream/api/v1/auth/me",
            rewrittenUrl("http://localhost/api/v1/auth/me", "https://example.test/nutstream"),
        )
    }

    @Test
    fun `ポート指定を引き継ぐ`() {
        assertEquals(
            "http://192.168.0.2:8080/api/v1/sync",
            rewrittenUrl("http://localhost/api/v1/sync", "http://192.168.0.2:8080"),
        )
    }

    @Test
    fun `クエリ文字列を保つ`() {
        assertEquals(
            "https://music.example.invalid/api/v1/cover/abc?size=512",
            rewrittenUrl(
                "http://localhost/api/v1/cover/abc?size=512",
                "https://music.example.invalid",
            ),
        )
    }

    @Test
    fun `サーバ未設定なら書き換えない`() {
        val original = requestTo("http://localhost/api/v1/sync")

        assertEquals(original.url, rewriter.rewrite(original, "").url)
    }

    @Test
    fun `URL として壊れている設定値は無視する`() {
        val original = requestTo("http://localhost/api/v1/sync")

        // スキームが無い。ここで例外を投げると全リクエストが落ちるため、素通しにする。
        assertEquals(original.url, rewriter.rewrite(original, "music.example.invalid").url)
    }
}
