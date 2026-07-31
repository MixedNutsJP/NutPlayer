package com.mixednuts.nutplayer.domain.playback

import com.mixednuts.nutplayer.domain.model.PlaybackQueue
import com.mixednuts.nutplayer.domain.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * テスト用の再生コントローラ。
 *
 * PlaybackController を domain のインターフェースにしたことで、Media3 も端末も
 * 使わずに UseCase の挙動を検証できる。
 */
class RecordingPlaybackController : PlaybackController {

    private val stateFlow = MutableStateFlow<PlaybackState>(PlaybackState.Idle)
    private val queueFlow = MutableStateFlow(PlaybackQueue.Empty)

    override val state: StateFlow<PlaybackState> = stateFlow.asStateFlow()
    override val queue: StateFlow<PlaybackQueue> = queueFlow.asStateFlow()

    override suspend fun setQueue(tracks: List<Track>, startIndex: Int) {
        queueFlow.value = PlaybackQueue(tracks, startIndex)
        queueFlow.value.current?.let { stateFlow.value = PlaybackState.Playing(it, 0L) }
    }

    override fun play() = Unit

    override fun pause() = Unit

    override fun seekTo(positionMs: Long) = Unit

    override fun skipToNext() = Unit

    override fun skipToPrevious() = Unit

    override suspend fun stopAndClear() {
        queueFlow.value = PlaybackQueue.Empty
        stateFlow.value = PlaybackState.Idle
    }
}
