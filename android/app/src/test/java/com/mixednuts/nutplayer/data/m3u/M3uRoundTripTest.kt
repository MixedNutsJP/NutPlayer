package com.mixednuts.nutplayer.data.m3u

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.model.AudioQuality
import com.mixednuts.nutplayer.domain.model.Playlist
import com.mixednuts.nutplayer.domain.model.PlaylistEntry
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.SeriesName
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.playlist.MatchSource
import com.mixednuts.nutplayer.domain.playlist.TrackMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **書いて読んで同じ曲に戻ること。**
 *
 * プレイリストはサーバに複製が無く、エクスポートが唯一の退避手段になる
 * （docs/adr/0015）。往復が壊れると退避の意味が消えるので、ここを最優先で固定する。
 */
class M3uRoundTripTest {

    private val writer = M3uWriter()
    private val parser = M3uParser()
    private val matcher = TrackMatcher()

    private fun track(
        id: Long,
        title: String,
        albumId: String = "album-$id",
        artist: String = "アーティスト$id",
        relativePath: String? = "シリーズ/アルバム/$id $title.flac",
    ) = Track(
        id = TrackId(id),
        title = title,
        artist = artist,
        albumId = AlbumId(albumId),
        albumTitle = "アルバム",
        albumArtist = ArtistName("アルバムアーティスト"),
        series = SeriesName("シリーズ"),
        relativePath = relativePath,
        discNumber = 1,
        trackNumber = id.toInt(),
        durationSeconds = 200.0 + id,
        quality = AudioQuality(AudioCodec.FLAC, 44_100, 16, 2, 1_000),
        hasArtwork = true,
    )

    private fun playlistOf(tracks: List<Track>) = Playlist(
        id = PlaylistId(1),
        name = "お気に入り",
        entries = tracks.mapIndexed { index, t ->
            PlaylistEntry(index, t.id, t.title, t)
        },
    )

    private fun roundTrip(library: List<Track>, playlist: Playlist): List<Track> {
        val text = writer.write(playlist) { "https://example.com/api/v1/stream/${it.id.value}" }
        val document = parser.parse(text)
        val index = matcher.index(library)
        return document.entries.mapNotNull { entry ->
            val hint = entry.hint as? NutPlayerHint.Known
            index.resolve(entry.uri, hint?.trackId, hint?.albumId, entry.displayName)?.track
        }
    }

    @Test
    fun `往復が恒等になる`() {
        val library = (1L..5L).map { track(it, "曲$it") }
        val playlist = playlistOf(library)

        assertEquals(library.map { it.id }, roundTrip(library, playlist).map { it.id })
    }

    @Test
    fun `順序が保たれる`() {
        val library = (1L..5L).map { track(it, "曲$it") }
        val shuffled = listOf(library[3], library[0], library[4], library[1], library[2])

        val restored = roundTrip(library, playlistOf(shuffled))

        assertEquals(shuffled.map { it.id }, restored.map { it.id })
    }

    @Test
    fun `rel_path が無くても往復する`() {
        // サーバが未対応の版。URI 行はストリーム URL に落ちるが、
        // #NUTPLAYER: が復元を担うので往復は成立する（docs/adr/0017）。
        val library = (1L..3L).map { track(it, "曲$it", relativePath = null) }

        assertEquals(library.map { it.id }, roundTrip(library, playlistOf(library)).map { it.id })
    }

    @Test
    fun `記号や日本語を含む曲名でも往復する`() {
        val library = listOf(
            track(1, "μ's Best Album"),
            track(2, "ときめき分類学!!"),
            track(3, "恋のシグナルRin rin rin!"),
            track(4, "いちごパフェが止まらない"),
            track(5, "KMAアイドル部十闇鍋十どるちぇっ☆≡"),
            track(6, "SET LIST ～グレイテストソングス～"),
            track(7, "AKB48 (アンダーガールズ)"),
        )

        assertEquals(library.map { it.id }, roundTrip(library, playlistOf(library)).map { it.id })
    }

    @Test
    fun `id が振り直されても album_id で戻る`() {
        // サーバが全再取り込みして id が変わった想定。
        val before = (1L..3L).map { track(it, "曲$it") }
        val after = before.mapIndexed { index, t ->
            t.copy(id = TrackId(t.id.value + 100), trackNumber = index + 1)
        }

        val text = writer.write(playlistOf(before)) { "https://example.com/${it.id.value}" }
        val index = matcher.index(after)
        val resolved = parser.parse(text).entries.mapNotNull { entry ->
            val hint = entry.hint as? NutPlayerHint.Known
            index.resolve(entry.uri, hint?.trackId, hint?.albumId, entry.displayName)
        }

        assertEquals(3, resolved.size)
        assertEquals(after.map { it.id }, resolved.map { it.track.id })
        // 段1では当たらず、段2に落ちていること。
        assertTrue(resolved.all { it.source == MatchSource.AlbumIdAndTitle })
    }

    @Test
    fun `id が別の曲に付け替わっていたら採用しない`() {
        // これが最悪の壊れ方。id だけ信じると「別の曲が入っている」状態になる。
        val original = track(1, "本来の曲", albumId = "album-A")
        val hijacked = track(1, "まったく別の曲", albumId = "album-B")

        val text = writer.write(playlistOf(listOf(original))) { "https://example.com/1" }
        val index = matcher.index(listOf(hijacked))
        val entry = parser.parse(text).entries.single()
        val hint = entry.hint as NutPlayerHint.Known

        val resolved = index.resolve(entry.uri, hint.trackId, hint.albumId, entry.displayName)

        // album_id も曲名も一致しないので、段2以降でも当たらない。
        assertEquals(null, resolved)
    }

    @Test
    fun `解決できない曲も書き出しから落とさない`() {
        // 落とすと、退避したファイルから曲が黙って減る。
        val playlist = Playlist(
            id = PlaylistId(1),
            name = "欠けたプレイリスト",
            entries = listOf(
                PlaylistEntry(0, TrackId(1), "消えた曲", track = null),
                PlaylistEntry(1, TrackId(2), "残っている曲", track = track(2, "残っている曲")),
            ),
        )

        val text = writer.write(playlist) { "https://example.com/${it.id.value}" }
        val entries = parser.parse(text).entries

        assertEquals(2, entries.size)
        assertEquals("消えた曲", entries[0].displayName)
        assertEquals(NutPlayerHint.Known(1L, null), entries[0].hint)
    }

    @Test
    fun `ライブラリが復旧すれば欠けていた曲も戻る`() {
        val missing = track(1, "消えた曲")
        val playlist = Playlist(
            id = PlaylistId(1),
            name = "p",
            entries = listOf(PlaylistEntry(0, TrackId(1), "消えた曲", track = null)),
        )

        val text = writer.write(playlist) { "https://example.com/1" }
        val index = matcher.index(listOf(missing))
        val entry = parser.parse(text).entries.single()
        val hint = entry.hint as NutPlayerHint.Known

        val resolved = index.resolve(entry.uri, hint.trackId, hint.albumId, entry.displayName)

        assertEquals(missing.id, resolved?.track?.id)
    }

    @Test
    fun `書き出しは EXTM3U で始まる`() {
        val text = writer.write(playlistOf(listOf(track(1, "曲")))) { "https://example.com/1" }

        assertTrue(text.startsWith("#EXTM3U\n"))
    }
}
