package com.mixednuts.nutplayer.local

import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.tag.AudioFileRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

/**
 * 外から開かれた1曲の組み立て（docs/adr/0079 決定1・5）。
 *
 * **音源は作らない。** タグの読み取りは各読み手の責任で、
 * ここが見るのは**埋め方と id の作り方**。
 */
class OneOffTrackFactoryTest {

    private val factory = OneOffTrackFactory()

    /** 中身が空の音源。**タグは読めない**ので、埋め方だけが見える。 */
    private fun file(name: String, bytes: ByteArray = ByteArray(0)) = object : AudioFileRef {
        override val fileName: String = name
        override val sizeBytes: Long = bytes.size.toLong()
        override fun openStream(): InputStream = ByteArrayInputStream(bytes)
    }

    @Test
    fun `タグが無ければファイル名が曲名になる`() {
        val one = factory.create(file("Love marginal.flac"), "C:/music/Love marginal.flac")

        assertEquals("Love marginal", one.track.title)
        assertEquals(AudioCodec.FLAC, one.track.quality.codec)
    }

    /**
     * **ALBUMARTIST を空にしない**（docs/adr/0003 の集約キー）。
     * 空だと画面に無題のアーティストが出る。
     */
    @Test
    fun `アーティストとアルバムに分かる文言を置く`() {
        val one = factory.create(file("x.flac"), "C:/music/x.flac")

        assertEquals(OneOffTrackFactory.UNKNOWN_ARTIST, one.track.albumArtist.value)
        assertEquals(OneOffTrackFactory.UNKNOWN_ALBUM, one.track.albumTitle)
    }

    /**
     * **相対パスを持たせない**（docs/adr/0079 決定4）。
     *
     * 入れてしまうと `OfflineAudioSourceFactory` や `LocalTrackUris` が
     * **根の下だと思って解決しに行って失敗する。**
     */
    @Test
    fun `相対パスは持たない`() {
        val one = factory.create(file("x.flac"), "C:/music/x.flac")
        assertNull(one.track.relativePath)
    }

    /** 開く手はそのまま持つ。**再生の宛先になる。** */
    @Test
    fun `開く手をそのまま持つ`() {
        val location = "content://com.android.externalstorage.documents/document/primary%3Ax.flac"
        assertEquals(location, factory.create(file("x.flac"), location).location)
    }

    // ---- id（決定5） ----

    /** **同じファイルを2回開けば同じ id。** キューの引き当てが安定する。 */
    @Test
    fun `同じ開く手なら同じ id`() {
        val a = factory.create(file("x.flac"), "C:/music/x.flac")
        val b = factory.create(file("x.flac"), "C:/music/x.flac")
        assertEquals(a.track.id, b.track.id)
    }

    @Test
    fun `別の開く手なら別の id`() {
        val a = factory.create(file("x.flac"), "C:/music/x.flac")
        val b = factory.create(file("x.flac"), "D:/other/x.flac")
        assertNotEquals(a.track.id, b.track.id)
    }

    /** `location` が id の素。**ファイル名ではない**（同名の別ファイルを区別する）。 */
    @Test
    fun `id の素は開く手でファイル名ではない`() {
        val one = factory.create(file("x.flac"), "C:/music/x.flac")
        assertEquals(LocalIds.trackId("C:/music/x.flac"), one.track.id)
    }

    // ---- 形式 ----

    /**
     * **鳴らせるかの判定をここでしない**（docs/adr/0079 決定9）。
     *
     * `m4a` は Windows では鳴らないが Android では鳴る。
     * platform ごとに違うので、呼ぶ側が断る。
     */
    @Test
    fun `読み手を持たない形式でも作る`() {
        val one = factory.create(file("x.m4a"), "C:/music/x.m4a")

        assertEquals("x", one.track.title)
        assertEquals(AudioCodec.AAC, one.track.quality.codec)
    }

    @Test
    fun `拡張子が無くても作る`() {
        val one = factory.create(file("x"), "C:/music/x")
        assertEquals("x", one.track.title)
    }

    /** 点を含むファイル名。**最後の点から後ろだけを拡張子とみなす。** */
    @Test
    fun `点を含むファイル名でも拡張子を取り違えない`() {
        val one = factory.create(file("01. Love marginal.flac"), "C:/music/01. Love marginal.flac")

        assertEquals("01. Love marginal", one.track.title)
        assertEquals(AudioCodec.FLAC, one.track.quality.codec)
    }
}
