package com.mixednuts.nutplayer.domain.playback

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.model.AudioQuality
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * キューの面のまとめ方（docs/adr/0062 決定3・決定5）。
 *
 * **添字が命。** 行を押して飛ぶ先はキューの添字なので、
 * まとめ直した結果が元の並びとずれると別の曲が鳴る。
 *
 * Windows と Android が同じものを使う（docs/adr/0067 決定5）。
 */
class QueueGroupTest {

    @Test
    fun `連続する同じアルバムを1つにまとめる`() {
        val groups = QueueGroup.of(
            listOf(
                track(1, album = "a"),
                track(2, album = "a"),
                track(3, album = "b"),
            ),
        )

        assertEquals(2, groups.size)
        assertEquals(listOf(0, 1), groups[0].entries.map { it.index })
        assertEquals(listOf(2), groups[1].entries.map { it.index })
    }

    @Test
    fun `離れて出てきた同じアルバムは別のまとまりにする`() {
        val groups = QueueGroup.of(
            listOf(
                track(1, album = "a"),
                track(2, album = "b"),
                track(3, album = "a"),
            ),
        )

        // 1つに寄せると、まとまりの中の並びとキューの並びが食い違う。
        assertEquals(3, groups.size)
        assertEquals(listOf(0), groups[0].entries.map { it.index })
        assertEquals(listOf(2), groups[2].entries.map { it.index })
    }

    @Test
    fun `添字はキューの並びのまま通る`() {
        val tracks = List(10) { track(it.toLong(), album = "album-${it / 3}") }

        val indexes = QueueGroup.of(tracks).flatMap { group -> group.entries.map { it.index } }

        assertEquals(tracks.indices.toList(), indexes)
    }

    @Test
    fun `空のキューはまとまりを作らない`() {
        assertTrue(QueueGroup.of(emptyList()).isEmpty())
    }

    @Test
    fun `曲番が無ければまとまりの中の位置を振る`() {
        val rows = QueueRow.of(
            QueueGroup.of(
                listOf(
                    track(1, album = "a", trackNumber = null),
                    track(2, album = "a", trackNumber = null),
                ),
            ),
        )

        assertEquals(listOf(1, 2), rows.filterIsInstance<QueueRow.Song>().map { it.number })
    }

    @Test
    fun `曲番があればそちらを出す`() {
        val rows = QueueRow.of(
            QueueGroup.of(listOf(track(1, album = "a", trackNumber = 7))),
        )

        assertEquals(listOf(7), rows.filterIsInstance<QueueRow.Song>().map { it.number })
    }

    @Test
    fun `見出しを挟んだ上で、いま鳴っている曲の行を数えられる`() {
        val rows = QueueRow.of(
            QueueGroup.of(
                listOf(
                    track(1, album = "a"),
                    track(2, album = "a"),
                    track(3, album = "b"),
                ),
            ),
        )

        // [見出し a][曲0][曲1][見出し b][曲2]
        assertEquals(5, rows.size)
        assertEquals(1, QueueRow.positionOf(rows, 0))
        assertEquals(2, QueueRow.positionOf(rows, 1))
        assertEquals(4, QueueRow.positionOf(rows, 2))
    }

    @Test
    fun `キューに無い添字は先頭に落とす`() {
        // キューが差し替わった直後に呼ばれうる。例外にすると面を開いた瞬間に落ちる。
        assertEquals(0, QueueRow.positionOf(emptyList(), 3))
        assertEquals(0, QueueRow.positionOf(QueueRow.of(QueueGroup.of(listOf(track(1)))), 9))
    }

    private fun track(
        id: Long,
        album: String = "album",
        trackNumber: Int? = null,
    ): Track = Track(
        id = TrackId(id),
        title = "title-$id",
        artist = "artist",
        albumId = AlbumId(album),
        albumTitle = album,
        albumArtist = ArtistName("album artist"),
        series = "series",
        relativePath = null,
        discNumber = null,
        trackNumber = trackNumber,
        durationSeconds = 100.0,
        quality = AudioQuality(AudioCodec.FLAC, 44_100, 16, 2, null),
        hasArtwork = true,
    )
}
