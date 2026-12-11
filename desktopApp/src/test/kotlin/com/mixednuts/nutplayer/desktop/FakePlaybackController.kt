package com.mixednuts.nutplayer.desktop

import com.mixednuts.nutplayer.domain.model.PlaybackQueue
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.domain.playback.PlaybackMode
import com.mixednuts.nutplayer.domain.playback.PlaybackState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 頼まれたことだけを覚える [PlaybackController]。**音は鳴らさない。**
 *
 * **1箇所に置く。** 単発の試験（`OpenFilePlayerTest`）と
 * 画面の行き先の試験（`OneOffRoutingTest`）の両方が要るので、
 * 写しを2つ持つと片方を直したときにもう片方が古いまま残る。
 */
class FakePlaybackController : PlaybackController {

    /** 差し替えられたキューを古い順に。 */
    val queues = mutableListOf<List<Track>>()

    private val playCount = MutableStateFlow(0)
    private val stopCount = MutableStateFlow(0)

    val played: Int get() = playCount.value

    /** `stopAndClear` が呼ばれた回数。 */
    val stopped: Int get() = stopCount.value

    override val state: StateFlow<PlaybackState> = MutableStateFlow(PlaybackState.Idle)

    override val queue: StateFlow<PlaybackQueue> = MutableStateFlow(PlaybackQueue.Empty)

    override val mode: StateFlow<PlaybackMode> = MutableStateFlow(PlaybackMode.SEQUENTIAL)

    override suspend fun setQueue(tracks: List<Track>, startIndex: Int) {
        queues.add(tracks)
    }

    override fun play() {
        playCount.value += 1
    }

    override fun pause() = Unit
    override fun seekTo(positionMs: Long) = Unit
    override fun skipToNext() = Unit
    override fun skipToPrevious() = Unit
    override fun skipTo(index: Int) = Unit
    override fun setMode(mode: PlaybackMode) = Unit

    override suspend fun stopAndClear() {
        stopCount.value += 1
    }
}
