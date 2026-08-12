package com.mixednuts.nutplayer.domain.text

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * サーバ (tools/nas_lib.py の normalize_text) と規則が一致していることを、
 * 実ライブラリから採取した文字列で検証する。
 *
 * 片方だけ変えると検索が一致しなくなるため、ここが落ちたら両方を見直すこと。
 */
class TextNormalizerTest {

    @Test
    fun `全角英字を半角にする`() {
        assertEquals("land", TextNormalizer.normalize("ＬＡＮＤ"))
    }

    @Test
    fun `全角英数とハイフンと全角スペースを半角にする`() {
        // capsule のアルバム名。実ライブラリで全角化されていた。
        assertEquals(
            "rewind best-2 2005→2001",
            TextNormalizer.normalize("ｒｅｗｉｎｄ　ＢＥＳＴ－２　２００５→２００１"),
        )
    }

    @Test
    fun `チルダを全角チルダに統一する`() {
        val ascii = TextNormalizer.normalize("love collection ~mint~")
        val wave = TextNormalizer.normalize("love collection 〜mint〜")
        val fullwidth = TextNormalizer.normalize("love collection ～mint～")
        assertEquals(ascii, wave)
        assertEquals(ascii, fullwidth)
        assertEquals("love collection ～mint～", ascii)
    }

    @Test
    fun `NFKC で壊れる文字を保持する`() {
        // これらが潰れると集約キーが変わりアーティスト一覧が破綻する（docs/adr/0004）。
        assertEquals("μ's", TextNormalizer.normalize("μ's"))
        assertEquals("kmaアイドル部十闇鍋十どるちぇっ☆≡", TextNormalizer.normalize("KMAアイドル部十闇鍋十どるちぇっ☆≡"))
        assertEquals("♰闇鍋♰どるちぇっ☆彡", TextNormalizer.normalize("♰闇鍋♰どるちぇっ☆彡"))
    }

    @Test
    fun `全角アットマークを含むアーティスト名を壊さない`() {
        assertEquals("the idolm@ster", TextNormalizer.normalize("THE IDOLM@STER"))
    }

    @Test
    fun `日本語はそのまま保持する`() {
        assertEquals("いきものがかり", TextNormalizer.normalize("いきものがかり"))
    }

    @Test
    fun `空文字はそのまま返す`() {
        assertEquals("", TextNormalizer.normalize(""))
    }
}
