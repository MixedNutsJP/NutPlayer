package com.mixednuts.nutplayer.domain.playback

import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.result.AppError

/**
 * 再生状態。
 *
 * isLoading + error のようなフラグの並置にすると「読み込み中かつ失敗」という
 * 存在しない状態が表現できてしまうため sealed で持つ。
 */
sealed interface PlaybackState {

    /** 何も読み込まれていない。 */
    data object Idle : PlaybackState

    /**
     * **位置を持つ。** 未読込の位置へシークすると必ずここを経由するため、
     * 落とすとシークバーが 0 へ跳ね返る（docs/adr/0024）。
     * プレイヤーはシーク要求を受けた時点で目的地を返すので、ここには目的地が入る。
     */
    data class Buffering(val track: Track, val positionMs: Long) : PlaybackState

    data class Playing(val track: Track, val positionMs: Long) : PlaybackState

    data class Paused(val track: Track, val positionMs: Long) : PlaybackState

    data class Failed(val track: Track?, val error: AppError) : PlaybackState

    val currentTrack: Track?
        get() = when (this) {
            Idle -> null
            is Buffering -> track
            is Playing -> track
            is Paused -> track
            is Failed -> track
        }

    val isActive: Boolean
        get() = this is Playing || this is Buffering
}
