package com.mixednuts.nutplayer.domain.model

/** 再生キュー。不変で、変更は新しいインスタンスの生成で表す。 */
data class PlaybackQueue(
    val tracks: List<Track>,
    val currentIndex: Int,
) {
    init {
        require(currentIndex >= 0) { "currentIndex must not be negative but was $currentIndex" }
    }

    val current: Track?
        get() = tracks.getOrNull(currentIndex)

    val hasNext: Boolean
        get() = currentIndex + 1 < tracks.size

    val hasPrevious: Boolean
        get() = currentIndex > 0

    companion object {
        val Empty: PlaybackQueue = PlaybackQueue(tracks = emptyList(), currentIndex = 0)
    }
}
