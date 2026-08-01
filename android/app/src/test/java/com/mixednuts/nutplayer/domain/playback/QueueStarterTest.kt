package com.mixednuts.nutplayer.domain.playback

import com.mixednuts.nutplayer.data.fake.SampleLibrary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * `Random` を注入したので、開始位置を種で固定して検証できる。
 */
class QueueStarterTest {

    private val tracks = SampleLibrary.tracks

    private fun starter(controller: PlaybackController, seed: Int) =
        QueueStarter(controller, Random(seed))

    @Test
    fun `シャッフルしないときは指定された位置から始める`() = runTest {
        val controller = RecordingPlaybackController()

        starter(controller, seed = 0).start(tracks, startIndex = 3, shuffled = false)

        assertEquals(3, controller.queue.first().currentIndex)
        assertEquals(tracks, controller.queue.first().tracks)
        // モードには触らない。
        assertEquals(PlaybackMode.SEQUENTIAL, controller.mode.value)
    }

    @Test
    fun `シャッフルのときはシャッフルが ON になる`() = runTest {
        val controller = RecordingPlaybackController()

        starter(controller, seed = 0).start(tracks, startIndex = 0, shuffled = true)

        assertTrue(controller.mode.value.shuffleEnabled)
        assertEquals(PlaybackMode.SHUFFLE, controller.mode.value)
    }

    @Test
    fun `シャッフルのときはリピートの段を保つ`() = runTest {
        val controller = RecordingPlaybackController()
        controller.setMode(PlaybackMode.REPEAT_ALL)

        starter(controller, seed = 0).start(tracks, startIndex = 0, shuffled = true)

        // 利用者が明示的に選んだリピート設定を勝手に外さない。
        assertEquals(PlaybackMode.SHUFFLE_REPEAT_ALL, controller.mode.value)
    }

    @Test
    fun `1曲リピート中でもリピートの段を保つ`() = runTest {
        val controller = RecordingPlaybackController()
        controller.setMode(PlaybackMode.REPEAT_ONE)

        starter(controller, seed = 0).start(tracks, startIndex = 0, shuffled = true)

        assertEquals(PlaybackMode.SHUFFLE_REPEAT_ONE, controller.mode.value)
    }

    @Test
    fun `シャッフルのときは開始位置がキューの範囲に収まる`() = runTest {
        // 種を変えても範囲外に出ないこと。件数を直書きしないので曲が増えても壊れない。
        (0 until 50).forEach { seed ->
            val controller = RecordingPlaybackController()
            starter(controller, seed).start(tracks, startIndex = 0, shuffled = true)
            val index = controller.queue.first().currentIndex
            assertTrue("種 $seed で範囲外: $index", index in tracks.indices)
        }
    }

    @Test
    fun `シャッフルのときは指定された開始位置を使わない`() = runTest {
        // 「先頭から」ではなく「無作為な曲から」始まることが要件。
        val picked = (0 until 50).map { seed ->
            val controller = RecordingPlaybackController()
            starter(controller, seed).start(tracks, startIndex = 0, shuffled = true)
            controller.queue.first().currentIndex
        }

        assertTrue("常に同じ位置から始まっている: ${picked.distinct()}", picked.distinct().size > 1)
    }

    @Test
    fun `空のキューでは何もしない`() = runTest {
        val controller = RecordingPlaybackController()

        starter(controller, seed = 0).start(emptyList(), startIndex = 0, shuffled = true)

        // nextInt(0) は例外になるので、ここへ到達すること自体が検証。
        assertEquals(0, controller.queue.first().tracks.size)
        assertEquals(PlaybackMode.SEQUENTIAL, controller.mode.value)
    }
}
