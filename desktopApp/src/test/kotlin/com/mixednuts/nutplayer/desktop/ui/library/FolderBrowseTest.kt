package com.mixednuts.nutplayer.desktop.ui.library

import com.mixednuts.nutplayer.domain.folder.FolderNode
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
 * [FolderBrowse] の列の組み立て（docs/adr/0047）。
 *
 * **階層の深さは決め打てない。** 潜った分だけ列が増え、
 * 開いた先が空なら列を足さない。ここを間違えると空の列が場所を取る。
 */
class FolderBrowseTest {

    private val children = mapOf(
        "" to listOf(directory("ラブライブ", 300), directory("ゆず", 252)),
        "ラブライブ" to listOf(directory("ラブライブ/Aqours", 120)),
        "ラブライブ/Aqours" to listOf(song("ラブライブ/Aqours", "01.flac", 1)),
        "ゆず" to emptyList(),
    )

    private fun browse(path: String) = FolderBrowse.of(path) { children[it].orEmpty() }

    @Test
    fun `ルートは1列だけ`() {
        val result = browse("")

        assertTrue(result.isRoot)
        assertEquals(1, result.columns.size)
        assertEquals(FolderBrowse.ROOT_TITLE, result.columns.single().title)
        assertEquals(2, result.columns.single().entries.size)
    }

    @Test
    fun `潜った分だけ列が増える`() {
        val result = browse("ラブライブ/Aqours")

        assertEquals(listOf("", "ラブライブ", "ラブライブ/Aqours"), result.columns.map { it.path })
        assertEquals(
            listOf(FolderBrowse.ROOT_TITLE, "ラブライブ", "Aqours"),
            result.columns.map { it.title },
        )
    }

    /** 右隣の列の元が分かること。**どこから潜ったかを列を跨いで示す**のに使う。 */
    @Test
    fun `各列は次に開いている子を指す`() {
        val result = browse("ラブライブ/Aqours")

        assertEquals(
            listOf("ラブライブ", "ラブライブ/Aqours", null),
            result.columns.map { it.selectedChildPath },
        )
    }

    @Test
    fun `開いた先が空なら列を足さない`() {
        val result = browse("ゆず")

        // ルートだけ。「ゆず」の列は中身が無いので置かない。
        assertEquals(listOf(""), result.columns.map { it.path })
    }

    @Test
    fun `木そのものが空でもルートの列は残る`() {
        val result = FolderBrowse.of("") { emptyList() }

        assertEquals(1, result.columns.size)
        assertTrue(result.columns.single().entries.isEmpty())
    }

    private fun directory(path: String, trackCount: Int) = FolderNode.Directory(
        name = path.substringAfterLast('/'),
        path = path,
        trackCount = trackCount,
    )

    private fun song(parent: String, name: String, id: Long) = FolderNode.Song(
        name = name,
        track = Track(
            id = TrackId(id),
            title = name,
            artist = "artist",
            albumId = AlbumId("album"),
            albumTitle = "album",
            albumArtist = ArtistName("artist"),
            series = "series",
            relativePath = "$parent/$name",
            discNumber = 1,
            trackNumber = 1,
            durationSeconds = 120.0,
            quality = AudioQuality(
                codec = AudioCodec.FLAC,
                sampleRateHz = 44_100,
                bitDepth = 16,
                channels = 2,
                bitrateKbps = null,
            ),
            hasArtwork = false,
        ),
    )
}
