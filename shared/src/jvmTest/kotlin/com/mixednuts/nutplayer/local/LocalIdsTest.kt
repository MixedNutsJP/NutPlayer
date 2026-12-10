package com.mixednuts.nutplayer.local

import com.mixednuts.nutplayer.domain.model.ArtistName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * オフラインの id（docs/adr/0070 決定3、docs/05 §5.1）。
 *
 * **ここが狂うとプレイリストが別の曲を指す。** 落ちないので気づけない。
 */
class LocalIdsTest {

    @Test
    fun `同じ相対パスなら同じ id`() {
        val path = "ラブライブ/μ's/Snow halation/01 Snow halation.flac"
        assertEquals(LocalIds.trackId(path), LocalIds.trackId(path))
    }

    @Test
    fun `違う相対パスなら違う id`() {
        assertNotEquals(
            LocalIds.trackId("a/b/1.flac"),
            LocalIds.trackId("a/b/2.flac"),
        )
    }

    /**
     * **区切りを揃える。** Windows の `\` のまま作ると、
     * 同じ曲が OS をまたいだときに別の id になる。
     */
    @Test
    fun `区切りが違っても同じ id`() {
        assertEquals(
            LocalIds.trackId("ラブライブ/μ's/曲.flac"),
            LocalIds.trackId("ラブライブ\\μ's\\曲.flac"),
        )
    }

    @Test
    fun `日本語のパスでも安定する`() {
        val path = "東方Project/上海アリス幻樂団/第Ⅳ章①.flac"
        assertEquals(LocalIds.trackId(path), LocalIds.trackId(path))
    }

    /**
     * **アルバム id はサーバと同じ規則**（docs/04-api-design.md）。
     *
     * `md5(album_artist + U+001F + album)` の先頭 16 桁。
     * ここを変えると、オンラインで書き出した M3U がオフラインで畳めなくなる
     * （照合の段2。docs/adr/0017）。
     */
    @Test
    fun `アルバム id はサーバと同じ規則で 16 桁`() {
        val id = LocalIds.albumId(ArtistName("μ's"), "Snow halation")

        assertEquals("16 桁でない", 16, id.value.length)
        assertTrue("16 進でない", id.value.all { it.isDigit() || it in 'a'..'f' })
    }

    @Test
    fun `アルバム名が違えば id も違う`() {
        val artist = ArtistName("BUMP OF CHICKEN")
        assertNotEquals(
            LocalIds.albumId(artist, "jupiter"),
            LocalIds.albumId(artist, "COSMONAUT"),
        )
    }

    @Test
    fun `アーティストが違えば id も違う`() {
        assertNotEquals(
            LocalIds.albumId(ArtistName("A"), "BEST"),
            LocalIds.albumId(ArtistName("B"), "BEST"),
        )
    }

    /**
     * **区切りがあるから分けられる。**
     *
     * 連結して `md5("AB" + "C")` のようにしていると、
     * `("A", "BC")` と `("AB", "C")` が同じ id になる。
     */
    @Test
    fun `境界がずれても別の id になる`() {
        assertNotEquals(
            LocalIds.albumId(ArtistName("AB"), "C"),
            LocalIds.albumId(ArtistName("A"), "BC"),
        )
    }
}
