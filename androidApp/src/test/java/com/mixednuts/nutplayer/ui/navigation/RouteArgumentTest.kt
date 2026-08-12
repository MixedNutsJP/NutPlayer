package com.mixednuts.nutplayer.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 実ライブラリに存在する値で往復を固定する。
 * `android.net.Uri` を使っていたらこのテスト自体が書けない（docs/adr/0010）。
 */
class RouteArgumentTest {

    private fun assertRoundTrip(value: String) {
        assertEquals(value, RouteArgumentCodec.decode(RouteArgumentCodec.encode(value)))
    }

    @Test
    fun `アポストロフィを含むアーティスト名が往復する`() {
        assertRoundTrip("μ's")
    }

    @Test
    fun `スラッシュを含むシリーズ名が往復する`() {
        assertRoundTrip("V.A. / Various")
    }

    @Test
    fun `日本語と記号を含む値が往復する`() {
        assertRoundTrip("B小町 ルビー(CV：伊駒ゆりえ)、有馬かな(CV：潘めぐみ)、MEMちょ")
    }

    @Test
    fun `空文字が往復する`() {
        assertRoundTrip("")
    }

    @Test
    fun `パーセント記号を含む生文字列が往復する`() {
        // 二重エンコード / 二重デコードが起きていないことの確認。
        assertRoundTrip("100%")
        assertRoundTrip("%E3%83%A9")
    }

    @Test
    fun `符号化結果が route に安全な文字だけになる`() {
        val values = listOf("μ's", "V.A. / Various", "ラブライブ", "THE IDOLM@STER", "100%")
        val safe = Regex("^[A-Za-z0-9_-]*$")
        values.forEach { value ->
            val encoded = RouteArgumentCodec.encode(value)
            assertTrue(
                "符号化結果に route を壊す文字が含まれる: $value -> $encoded",
                safe.matches(encoded),
            )
        }
    }
}
