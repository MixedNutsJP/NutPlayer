package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.model.AudioQuality
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * プレイリストの保持（docs/adr/0055）。
 *
 * **Room の代わりに置いたものが、Room と同じ約束を守っているか**を見る。
 * 順序・同名・消えた曲の扱い・落ちても残ること。
 */
class DesktopPlaylistRepositoryTest {

    @Test
    fun `作ると一覧に出る`() = runBlocking {
        val repository = repositoryOf()

        repository.create("朝")

        val summaries = repository.observePlaylists().first()
        assertEquals(1, summaries.size)
        assertEquals("朝", summaries.first().name)
    }

    @Test
    fun `同名は上書きせず括弧を付ける`() = runBlocking {
        // **取り返しがつかないので上書きしない**（PlaylistRepository の契約）。
        val repository = repositoryOf()

        repository.create("朝")
        repository.create("朝")
        repository.create("朝")

        assertEquals(
            listOf("朝", "朝 (2)", "朝 (3)"),
            repository.observePlaylists().first().map { it.name },
        )
    }

    @Test
    fun `曲を足すと順に並ぶ`() = runBlocking {
        val repository = repositoryOf(library = listOf(track(1), track(2), track(3)))
        val id = repository.create("朝")

        repository.addTracks(id, listOf(track(1), track(2), track(3)))

        val playlist = repository.observePlaylist(id).first()
        assertEquals(listOf(0, 1, 2), playlist?.entries?.map { it.position })
        assertEquals(listOf(1L, 2L, 3L), playlist?.entries?.map { it.trackId.value })
    }

    @Test
    fun `同じ曲を2回入れられる`() = runBlocking {
        // 重複は許す（同じ曲を2回入れたい場面がある）。
        val repository = repositoryOf(library = listOf(track(1)))
        val id = repository.create("朝")

        repository.addTracks(id, listOf(track(1), track(1)))

        assertEquals(2, repository.observePlaylist(id).first()?.entries?.size)
    }

    @Test
    fun `消しても位置は隙間なく詰まる`() = runBlocking {
        // **0..n-1 の隙間なし**を保つ（docs/08 §1.2）。
        val repository = repositoryOf(library = listOf(track(1), track(2), track(3)))
        val id = repository.create("朝")
        repository.addTracks(id, listOf(track(1), track(2), track(3)))

        repository.removeEntry(id, position = 1)

        val playlist = repository.observePlaylist(id).first()
        assertEquals(listOf(0, 1), playlist?.entries?.map { it.position })
        assertEquals(listOf(1L, 3L), playlist?.entries?.map { it.trackId.value })
    }

    @Test
    fun `並べ替えても位置は隙間なく詰まる`() = runBlocking {
        val repository = repositoryOf(library = listOf(track(1), track(2), track(3)))
        val id = repository.create("朝")
        repository.addTracks(id, listOf(track(1), track(2), track(3)))

        repository.move(id, from = 0, to = 2)

        val playlist = repository.observePlaylist(id).first()
        assertEquals(listOf(0, 1, 2), playlist?.entries?.map { it.position })
        assertEquals(listOf(2L, 3L, 1L), playlist?.entries?.map { it.trackId.value })
    }

    @Test
    fun `ライブラリに居ない曲でも行は消さない`() = runBlocking {
        /*
         * **黙って減るより、減ったことが見えるほうがよい**（docs/08 §1.3）。
         * 曲名の控えで描き、再生できないことを示す。
         */
        val repository = repositoryOf(library = listOf(track(1)))
        val id = repository.create("朝")
        repository.addTracks(id, listOf(track(1), track(2, title = "消えた曲")))

        val playlist = repository.observePlaylist(id).first()
        assertEquals(2, playlist?.entries?.size)
        assertEquals(1, playlist?.missingCount)
        assertEquals("消えた曲", playlist?.entries?.last()?.displayTitle)
        assertEquals(listOf(1L), playlist?.playableTracks?.map { it.id.value })
    }

    @Test
    fun `同期し直すと解決できなかった曲が付き直る`() = runBlocking {
        // 保存しているのは id だけなので、ライブラリが揃えば勝手に解決する。
        val library = MutableStateFlow(listOf(track(1)))
        val repository = repositoryOf(libraryFlow = library)
        val id = repository.create("朝")
        repository.addTracks(id, listOf(track(1), track(2)))
        assertEquals(1, repository.observePlaylist(id).first()?.missingCount)

        library.value = listOf(track(1), track(2))

        assertEquals(0, repository.observePlaylist(id).first()?.missingCount)
    }

    @Test
    fun `落ちても残る`() = runBlocking {
        // **書いた時点で残る。** まとめ書きにすると、落ちたときに直近が消える。
        val files = InMemoryFiles()
        val first = repositoryOf(files = files)
        val id = first.create("朝")
        first.addTracks(id, listOf(track(1)))

        val reopened = repositoryOf(files = files, library = listOf(track(1)))

        val summaries = reopened.observePlaylists().first()
        assertEquals(listOf("朝"), summaries.map { it.name })
        assertEquals(1, summaries.first().trackCount)
    }

    @Test
    fun `開き直しても ID を再利用しない`() = runBlocking {
        /*
         * 1 から振り直すと、**消したプレイリストの ID を別のものが名乗る。**
         * 画面が古い ID を握っていると別のものを開く。
         */
        val files = InMemoryFiles()
        val first = repositoryOf(files = files)
        val kept = first.create("朝")
        first.create("夜")

        val reopened = repositoryOf(files = files)
        val fresh = reopened.create("新しい")

        assertTrue("既存の ID と衝突している", fresh.value > kept.value)
        assertEquals(3, reopened.observePlaylists().first().size)
    }

    @Test
    fun `消したプレイリストは開けない`() = runBlocking {
        val repository = repositoryOf()
        val id = repository.create("朝")

        repository.delete(id)

        assertNull(repository.observePlaylist(id).first())
    }

    @Test
    fun `名前を変えても同名は避ける`() = runBlocking {
        val repository = repositoryOf()
        repository.create("朝")
        val id = repository.create("夜")

        repository.rename(id, "朝")

        assertEquals(
            listOf("朝", "朝 (2)"),
            repository.observePlaylists().first().map { it.name },
        )
    }

    // ---- 道具 ----

    private fun repositoryOf(
        files: FileStore = InMemoryFiles(),
        library: List<Track> = emptyList(),
        libraryFlow: MutableStateFlow<List<Track>> = MutableStateFlow(library),
    ) = DesktopPlaylistRepository(PlaylistStore(files), libraryFlow)

    private fun track(id: Long, title: String = "曲$id") = Track(
        id = TrackId(id),
        title = title,
        artist = "演者",
        albumId = AlbumId("album"),
        albumTitle = "盤",
        albumArtist = ArtistName("演者"),
        series = "演者",
        relativePath = "演者/盤/$title.flac",
        discNumber = 1,
        trackNumber = id.toInt(),
        durationSeconds = 100.0,
        quality = AudioQuality(
            codec = AudioCodec.FLAC,
            sampleRateHz = 44_100,
            bitDepth = 16,
            channels = 2,
            bitrateKbps = null,
        ),
        hasArtwork = false,
    )

    /** ディスクを触らずに読み書きを見る。 */
    private class InMemoryFiles : FileStore {
        private val contents = mutableMapOf<String, String>()

        override fun read(fileName: String): String? = contents[fileName]

        override fun write(fileName: String, content: String) {
            contents[fileName] = content
        }

        override fun delete(fileName: String) {
            contents.remove(fileName)
        }
    }
}
