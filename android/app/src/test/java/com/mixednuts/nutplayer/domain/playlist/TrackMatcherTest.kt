package com.mixednuts.nutplayer.domain.playlist

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.model.AudioQuality
import com.mixednuts.nutplayer.domain.model.SeriesName
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 照合の5段（docs/08-playlist-and-m3u.md §4）。
 *
 * **どの段で当たるかまで固定する。** 上位の段が効かなくなったとき、
 * 下位が拾ってしまうと「動いているが遅い経路を通っている」状態に気づけない。
 */
class TrackMatcherTest {

    private fun track(
        id: Long,
        title: String,
        albumId: String = "album-A",
        path: String? = "シリーズ/アルバム/$title.flac",
    ) = Track(
        id = TrackId(id),
        title = title,
        artist = "実演者",
        albumId = AlbumId(albumId),
        albumTitle = "アルバム",
        albumArtist = ArtistName("アーティスト"),
        series = SeriesName("シリーズ"),
        relativePath = path,
        discNumber = 1,
        trackNumber = id.toInt(),
        durationSeconds = 200.0,
        quality = AudioQuality(AudioCodec.FLAC, 44_100, 16, 2, 1_000),
        hasArtwork = true,
    )

    private val library = listOf(
        track(1, "ひらがなけやき"),
        track(2, "僕らは今のなかで", albumId = "album-B", path = "ラブライブ/μ's/僕らは今のなかで.flac"),
        track(3, "Interlude", albumId = "album-C", path = "けいおん/放課後ティータイム/Interlude.flac"),
        track(4, "Interlude", albumId = "album-D", path = "AKB48/次の足跡/Interlude.flac"),
    )

    private val index = TrackMatcher().index(library)

    @Test
    fun `段1 id と曲名が一致すれば採る`() {
        val resolved = index.resolve(
            uri = "シリーズ/アルバム/ひらがなけやき.flac",
            trackId = 1,
            albumId = "album-A",
            titleHint = "アーティスト - ひらがなけやき",
        )

        assertEquals(TrackId(1), resolved?.track?.id)
        assertEquals(MatchSource.TrackId, resolved?.source)
    }

    @Test
    fun `段2 id が外れても album_id と曲名で採る`() {
        val resolved = index.resolve(
            uri = "どこか/別の場所/ひらがなけやき.flac",
            trackId = 999,
            albumId = "album-A",
            titleHint = "アーティスト - ひらがなけやき",
        )

        assertEquals(TrackId(1), resolved?.track?.id)
        assertEquals(MatchSource.AlbumIdAndTitle, resolved?.source)
    }

    @Test
    fun `段3 rel_path の完全一致で採る`() {
        val resolved = index.resolve(
            uri = "ラブライブ/μ's/僕らは今のなかで.flac",
            trackId = null,
            albumId = null,
            titleHint = null,
        )

        assertEquals(TrackId(2), resolved?.track?.id)
        assertEquals(MatchSource.ExactPath, resolved?.source)
    }

    @Test
    fun `段4 親フォルダとファイル名で採る`() {
        // 外部の M3U。先頭にプレフィックスが付いていてもフォルダ名で当たる。
        val resolved = index.resolve(
            uri = "/storage/emulated/0/Music/放課後ティータイム/01 Interlude.flac",
            trackId = null,
            albumId = null,
            titleHint = null,
        )

        assertEquals(TrackId(3), resolved?.track?.id)
        assertEquals(MatchSource.FolderAndFileName, resolved?.source)
    }

    @Test
    fun `段5 曲名が一意なら採る`() {
        val resolved = index.resolve(
            uri = "まったく違うパス/僕らは今のなかで.mp3",
            trackId = null,
            albumId = null,
            titleHint = null,
        )

        assertEquals(TrackId(2), resolved?.track?.id)
        assertEquals(MatchSource.UniqueTitle, resolved?.source)
    }

    @Test
    fun `曲名が一意でなければ採らない`() {
        // Interlude は2つある。同名異曲を取り違えるくらいなら未解決にする。
        val resolved = index.resolve(
            uri = "知らないフォルダ/Interlude.flac",
            trackId = null,
            albumId = null,
            titleHint = null,
        )

        assertNull(resolved)
    }

    @Test
    fun `id が別の曲に付け替わっていたら段1で採らない`() {
        // 最悪の壊れ方を防ぐ。id だけ信じると別の曲が入る。
        val resolved = index.resolve(
            uri = "どこか/Interlude.flac",
            trackId = 1,
            albumId = null,
            titleHint = "アーティスト - Interlude",
        )

        // 段1は曲名不一致で落ち、段5も一意でないので採らない。
        assertNull(resolved)
    }

    @Test
    fun `曲名の手掛かりが無ければ id を信じる`() {
        val resolved = index.resolve(uri = "", trackId = 1, albumId = null, titleHint = null)

        assertEquals(TrackId(1), resolved?.track?.id)
        assertEquals(MatchSource.TrackId, resolved?.source)
    }

    @Test
    fun `どれにも当たらなければ null`() {
        val resolved = index.resolve(
            uri = "知らない/曲.flac",
            trackId = null,
            albumId = null,
            titleHint = null,
        )

        assertNull(resolved)
    }
}
