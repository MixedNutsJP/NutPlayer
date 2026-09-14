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
    private val modeFlow = MutableStateFlow(PlaybackMode.Default)

    override val state: StateFlow<PlaybackState> = stateFlow.asStateFlow()
    override val queue: StateFlow<PlaybackQueue> = queueFlow.asStateFlow()
    override val mode: StateFlow<PlaybackMode> = modeFlow.asStateFlow()

    override suspend fun setQueue(tracks: List<Track>, startIndex: Int) {
        queueFlow.value = PlaybackQueue(tracks, startIndex)
        queueFlow.value.current?.let { stateFlow.value = PlaybackState.Playing(it, 0L) }
    }

    override fun play() = Unit

    override fun pause() = Unit

    override fun seekTo(positionMs: Long) = Unit

    override fun skipToNext() = Unit

    override fun skipToPrevious() = Unit

    /** 範囲外は無視する。本番（`DesktopPlayer` / `PlaybackConnection`）と同じ約束。 */
    override fun skipTo(index: Int) {
        val tracks = queueFlow.value.tracks
        if (index !in tracks.indices) return
        queueFlow.value = PlaybackQueue(tracks, index)
        queueFlow.value.current?.let { stateFlow.value = PlaybackState.Playing(it, 0L) }
    }

    // 本番は player へ書いて読み戻すが、ここでは即座に反映する。
    override fun setMode(mode: PlaybackMode) {
        modeFlow.value = mode
    }

    override suspend fun stopAndClear() {
        queueFlow.value = PlaybackQueue.Empty
        stateFlow.value = PlaybackState.Idle
    }
}
