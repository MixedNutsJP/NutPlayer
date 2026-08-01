package com.mixednuts.nutplayer.domain.playlist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 照合用の正規化（docs/08-playlist-and-m3u.md §5）。
 *
 * ここに並ぶ規則は思いつきではない。別プロジェクトで、全角「！」と半角「!」、
 * `…` と `...` の違いにより**既存曲を「無い」と誤判定し、
 * NAS から不要な重複ファイルを8曲ぶんコピーした**。その再発を防ぐための検証。
 */
class MatchKeyTest {

    private fun sameKey(a: String, b: String) =
        assertEquals("「$a」と「$b」が別扱いになった", MatchKey.ofTitle(a), MatchKey.ofTitle(b))

    @Test
    fun `全角と半角の感嘆符を同一視する`() {
        sameKey("ときめき分類学！！", "ときめき分類学!!")
    }

    @Test
    fun `全角と半角の疑問符と括弧を同一視する`() {
        sameKey("君のことが好きだから？", "君のことが好きだから?")
        sameKey("ひこうき雲（シアターガールズ ver.）", "ひこうき雲(シアターガールズ ver.)")
    }

    @Test
    fun `三点リーダと三つのドットを同一視する`() {
        // NFKC は … を変換しないので手で潰している。
        sameKey("そして…", "そして...")
    }

    @Test
    fun `各種チルダを同一視する`() {
        // U+301C（波ダッシュ）は NFKC でも変換されない。
        sameKey("SET LIST ～グレイテストソングス～", "SET LIST 〜グレイテストソングス〜")
        sameKey("SET LIST ~グレイテストソングス~", "SET LIST ～グレイテストソングス～")
    }

    @Test
    fun `全角英数を半角と同一視する`() {
        sameKey("ＡＫＢ４８", "AKB48")
    }

    @Test
    fun `大文字小文字を同一視する`() {
        sameKey("RIVER", "river")
    }

    @Test
    fun `μ が NFKC で潰れない`() {
        // NFKC を掛けると μ(U+03BC) が別文字になり、アーティスト名が壊れる（ADR-0004）。
        assertEquals("μ's", MatchKey.ofTitle("μ's"))
    }

    @Test
    fun `記号を含む名前が潰れない`() {
        // ☆ ≡ ♰ は実データに含まれる。落とすと別の曲と衝突しかねない。
        assertEquals(
            "kmaアイドル部十闇鍋十どるちぇっ☆≡",
            MatchKey.ofTitle("KMAアイドル部十闇鍋十どるちぇっ☆≡"),
        )
    }

    @Test
    fun `別の曲は別のキーになる`() {
        assertNotEquals(MatchKey.ofTitle("RIVER"), MatchKey.ofTitle("RIVERS"))
    }

    @Test
    fun `ファイル名から拡張子を落とす`() {
        assertEquals(MatchKey.ofTitle("ひらがなけやき"), MatchKey.ofFileName("ひらがなけやき.flac"))
        assertEquals(MatchKey.ofTitle("ひらがなけやき"), MatchKey.ofFileName("ひらがなけやき.mp3"))
    }

    @Test
    fun `ファイル名からトラック番号の接頭辞を落とす`() {
        val expected = MatchKey.ofTitle("ひらがなけやき")

        listOf(
            "07 ひらがなけやき.flac",
            "07-ひらがなけやき.flac",
            "002-ひらがなけやき.flac",
            "014_ひらがなけやき.flac",
            "7.ひらがなけやき.flac",
        ).forEach { assertEquals("「$it」が落ちていない", expected, MatchKey.ofFileName(it)) }
    }

    @Test
    fun `曲名の先頭が数字でも消しすぎない`() {
        // 「0と1の間」のような曲名を壊さないこと。区切り文字が続かなければ接頭辞ではない。
        assertEquals(MatchKey.ofTitle("0と1の間"), MatchKey.ofFileName("0と1の間.flac"))
    }

    @Test
    fun `先頭のドットは拡張子ではない`() {
        assertEquals(MatchKey.ofTitle(".hidden"), MatchKey.ofFileName(".hidden"))
    }

    @Test
    fun `親フォルダとファイル名を取り出す`() {
        val path = "ラブライブ/μ's/μ's Best Album [Disc 2]/恋のシグナルRin rin rin!.flac"

        assertEquals("μ's Best Album [Disc 2]", MatchKey.parentFolderOf(path))
        assertEquals("恋のシグナルRin rin rin!.flac", MatchKey.fileNameOf(path))
    }

    @Test
    fun `階層が無ければ親フォルダは空`() {
        assertEquals("", MatchKey.parentFolderOf("a.flac"))
        assertEquals("a.flac", MatchKey.fileNameOf("a.flac"))
    }
}
