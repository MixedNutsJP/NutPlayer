package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.PlaybackQueue
import com.mixednuts.nutplayer.domain.playback.PlaybackMode
import com.mixednuts.nutplayer.domain.playback.QueueStarter
import com.mixednuts.nutplayer.domain.playback.RecordingPlaybackController
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.fake.FakeLibraryRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * アーティスト単位の再生（docs/adr/0058）。
 *
 * 見たいのは**アルバムを跨いで揃うこと**と、**並びが画面と同じであること**。
 */
class PlayArtistUseCaseTest {

    private val library = FakeLibraryRepository()
    private val controller = RecordingPlaybackController()
    private val playArtist = PlayArtistUseCase(library, QueueStarter(controller, Random(0)))

    /** フェイクの「ゆず」。2アルバムに跨って3曲入っている。 */
    private val yuzu = ArtistName("ゆず")

    @Test
    fun `アルバムを跨いで全曲を載せる`() = runTest {
        val result = playArtist(yuzu)

        assertTrue(result is AppResult.Success)
        assertEquals(3, controller.queue.value.tracks.size)
        assertEquals(0, controller.queue.value.currentIndex)
    }

    @Test
    fun `同じアルバムの中は収録順に並ぶ`() = runTest {
        playArtist(yuzu)

        val titles = controller.queue.value.tracks.map { it.title }
        assertTrue(
            "収録順が崩れている: $titles",
            titles.indexOf("夏色") < titles.indexOf("栄光の架橋"),
        )
    }

    @Test
    fun `アルバムごとにまとまって並ぶ`() = runTest {
        playArtist(yuzu)

        // **曲をばらして混ぜない。** 画面のアルバム一覧を上から辿った並びにする。
        val albums = controller.queue.value.tracks.map { it.albumId.value }
        assertEquals(albums.distinct().size, albums.zipWithNext().count { it.first != it.second } + 1)
    }

    @Test
    fun `曲の無いアーティストは NotFound を返しキューを触らない`() = runTest {
        val result = playArtist(ArtistName("居ない人"))

        assertEquals(AppResult.Failure(AppError.NotFound("artist 居ない人")), result)
        assertEquals(PlaybackQueue.Empty, controller.queue.value)
    }

    @Test
    fun `シャッフル再生はシャッフルを ON にして全曲を載せる`() = runTest {
        val result = playArtist(yuzu, shuffled = true)

        assertTrue(result is AppResult.Success)
        assertTrue(controller.mode.value.shuffleEnabled)
        assertEquals(3, controller.queue.value.tracks.size)
        assertTrue(controller.queue.value.currentIndex in 0..2)
    }

    @Test
    fun `曲の無いアーティストはシャッフル再生でもモードを変えない`() = runTest {
        playArtist(ArtistName("居ない人"), shuffled = true)

        assertEquals(PlaybackMode.SEQUENTIAL, controller.mode.value)
    }
}
