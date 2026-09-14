package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.fake.FakeLibraryRepository
import com.mixednuts.nutplayer.fake.SampleLibrary
import com.mixednuts.nutplayer.fake.FakePlaylistRepository
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.domain.playback.PlaybackMode
import com.mixednuts.nutplayer.domain.playback.PlaybackState
import com.mixednuts.nutplayer.domain.playback.QueueStarter
import com.mixednuts.nutplayer.domain.model.PlaybackQueue
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

private class RecordingPlaybackController : PlaybackController {
    val queued = MutableStateFlow<List<Track>>(emptyList())
    val startIndexes = MutableStateFlow<List<Int>>(emptyList())

    private val modeFlow = MutableStateFlow(PlaybackMode.Default)

    override val state: StateFlow<PlaybackState> = MutableStateFlow(PlaybackState.Idle)
    override val queue: StateFlow<PlaybackQueue> = MutableStateFlow(PlaybackQueue(emptyList(), 0))
    override val mode: StateFlow<PlaybackMode> = modeFlow

    override suspend fun setQueue(tracks: List<Track>, startIndex: Int) {
        queued.value = tracks
        startIndexes.value = startIndexes.value + startIndex
    }

    override fun play() = Unit
    override fun pause() = Unit
    override fun seekTo(positionMs: Long) = Unit
    override fun skipToNext() = Unit
    override fun skipToPrevious() = Unit
    override fun skipTo(index: Int) = Unit
    override fun setMode(mode: PlaybackMode) {
        modeFlow.value = mode
    }
    override suspend fun stopAndClear() = Unit
}

/**
 * プレイリストの規則を Fake で固定する。
 *
 * Room の SQL と `@Transaction` は `androidTest` が無いため検証できない（v2 と同じ制約）。
 * ここで固めるのは**規則**であり、DAO の実挙動は実機確認に回す。
 */
class PlaylistUseCaseTest {

    private val playlists = FakePlaylistRepository()
    private val library = FakeLibraryRepository()
    private val playback = RecordingPlaybackController()

    private val create = CreatePlaylistUseCase(playlists)
    private val rename = RenamePlaylistUseCase(playlists)
    private val delete = DeletePlaylistUseCase(playlists)
    private val addTracks = AddTracksToPlaylistUseCase(playlists, library)
    private val removeEntry = RemovePlaylistEntryUseCase(playlists)
    private val move = MovePlaylistEntryUseCase(playlists)
    private val observe = ObservePlaylistsUseCase(playlists)
    private val play = PlayPlaylistUseCase(playlists, QueueStarter(playback, Random(0)))

    /** Fake のサンプルから先頭 [count] 曲。同一アルバムに揃える必要はない。 */
    private fun someTracks(count: Int): List<Track> = SampleLibrary.tracks.take(count)

    @Test
    fun `作成すると一覧に出る`() = runTest {
        create("お気に入り")

        val summaries = observe().first()
        assertEquals(1, summaries.size)
        assertEquals("お気に入り", summaries.first().name)
        assertEquals(0, summaries.first().trackCount)
    }

    @Test
    fun `同名で作ると括弧2が付く。上書きしない`() = runTest {
        create("お気に入り")
        create("お気に入り")
        create("お気に入り")

        val names = observe().first().map { it.name }
        assertEquals(listOf("お気に入り", "お気に入り (2)", "お気に入り (3)"), names)
    }

    @Test
    fun `空白だけの名前は既定名になる`() = runTest {
        create("   ")

        assertEquals("新しいプレイリスト", observe().first().first().name)
    }

    @Test
    fun `空白だけへの改名は無視する`() = runTest {
        val id = create("お気に入り")

        rename(id, "  ")

        assertEquals("お気に入り", observe().first().first().name)
    }

    @Test
    fun `曲を足すと末尾に付き、位置が0から詰まる`() = runTest {
        val id = create("お気に入り")
        val tracks = someTracks(3)

        addTracks(id, tracks.take(2))
        addTracks(id, tracks.drop(2))

        val playlist = requireNotNull(playlists.observePlaylist(id).first())
        assertEquals(listOf(0, 1, 2), playlist.entries.map { it.position })
        assertEquals(tracks.map { it.id }, playlist.entries.map { it.trackId })
    }

    @Test
    fun `削除すると位置が詰め直される`() = runTest {
        val id = create("お気に入り")
        val tracks = someTracks(3)
        addTracks(id, tracks)

        removeEntry(id, position = 0)

        val playlist = requireNotNull(playlists.observePlaylist(id).first())
        assertEquals(listOf(0, 1), playlist.entries.map { it.position })
        assertEquals(tracks.drop(1).map { it.id }, playlist.entries.map { it.trackId })
    }

    @Test
    fun `並べ替えても位置が0から詰まったまま`() = runTest {
        val id = create("お気に入り")
        val tracks = someTracks(3)
        addTracks(id, tracks)

        move(id, from = 2, to = 0)

        val playlist = requireNotNull(playlists.observePlaylist(id).first())
        assertEquals(listOf(0, 1, 2), playlist.entries.map { it.position })
        assertEquals(tracks[2].id, playlist.entries.first().trackId)
    }

    @Test
    fun `プレイリストを消すと一覧から消える`() = runTest {
        val id = create("お気に入り")
        addTracks(id, someTracks(2))

        delete(id)

        assertTrue(observe().first().isEmpty())
        assertEquals(null, playlists.observePlaylist(id).first())
    }

    @Test
    fun `再生はキューに載せる`() = runTest {
        val id = create("お気に入り")
        val tracks = someTracks(3)
        addTracks(id, tracks)

        val result = play(id, startAtPosition = 1)

        assertTrue(result is AppResult.Success)
        assertEquals(tracks.map { it.id }, playback.queued.value.map { it.id })
        assertEquals(listOf(1), playback.startIndexes.value)
    }

    @Test
    fun `空のプレイリストは再生できない`() = runTest {
        val id = create("空")

        val result = play(id)

        assertTrue(result is AppResult.Failure)
        assertTrue(playback.queued.value.isEmpty())
    }

    @Test
    fun `存在しないプレイリストは再生できない`() = runTest {
        val result = play(PlaylistId(999))

        assertTrue(result is AppResult.Failure)
    }
}
