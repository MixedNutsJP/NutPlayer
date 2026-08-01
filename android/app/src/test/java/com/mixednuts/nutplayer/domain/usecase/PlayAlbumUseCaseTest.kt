package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.data.fake.FakeLibraryRepository
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.PlaybackQueue
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.playback.PlaybackMode
import com.mixednuts.nutplayer.domain.playback.QueueStarter
import com.mixednuts.nutplayer.domain.playback.RecordingPlaybackController
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * PlaybackController を domain のインターフェースにしたことで、
 * Media3 も端末も無しにキュー投入の挙動を検証できる。
 */
class PlayAlbumUseCaseTest {

    private val library = FakeLibraryRepository()
    private val controller = RecordingPlaybackController()
    private val playAlbum = PlayAlbumUseCase(library, QueueStarter(controller, Random(0)))

    /** フェイクの μ's アルバム。2曲入っている。 */
    private val musAlbum = AlbumId("lovelive-ms-best")

    @Test
    fun `startAt を省略するとアルバム先頭から再生する`() = runTest {
        val result = playAlbum(musAlbum)

        assertTrue(result is AppResult.Success)
        val queue = controller.queue.value
        assertEquals(2, queue.tracks.size)
        assertEquals(0, queue.currentIndex)
        assertEquals("僕らは今のなかで", queue.current?.title)
    }

    @Test
    fun `startAt を指定するとその曲から再生する`() = runTest {
        playAlbum(musAlbum, startAt = TrackId(2))

        val queue = controller.queue.value
        assertEquals(1, queue.currentIndex)
        assertEquals("Snow halation", queue.current?.title)
    }

    @Test
    fun `キューに存在しない startAt は先頭にフォールバックする`() = runTest {
        playAlbum(musAlbum, startAt = TrackId(999))

        assertEquals(0, controller.queue.value.currentIndex)
    }

    @Test
    fun `曲の無いアルバムは NotFound を返しキューを触らない`() = runTest {
        val result = playAlbum(AlbumId("does-not-exist"))

        assertEquals(AppResult.Failure(AppError.NotFound("album does-not-exist")), result)
        assertEquals(PlaybackQueue.Empty, controller.queue.value)
    }

    @Test
    fun `シャッフル再生はシャッフルを ON にしてアルバムを載せる`() = runTest {
        val result = playAlbum(musAlbum, shuffled = true)

        assertTrue(result is AppResult.Success)
        assertTrue(controller.mode.value.shuffleEnabled)
        assertEquals(2, controller.queue.value.tracks.size)
        assertTrue(controller.queue.value.currentIndex in 0..1)
    }

    @Test
    fun `曲の無いアルバムはシャッフル再生でもモードを変えない`() = runTest {
        playAlbum(AlbumId("does-not-exist"), shuffled = true)

        assertEquals(PlaybackMode.SEQUENTIAL, controller.mode.value)
    }
}
