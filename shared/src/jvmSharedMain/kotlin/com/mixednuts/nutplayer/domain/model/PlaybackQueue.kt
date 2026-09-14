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

    /*
     * **`hasNext` / `hasPrevious` はここに置かない**（docs/adr/0064 決定2）。
     *
     * [currentIndex] は**並びの中の位置**で、再生順の中の位置ではない。
     * 「次があるか」を並びの末尾かどうかで答えると、シャッフル中はもちろん、
     * 順再生＋リピート ALL でも**押せば効くのに押せないように見せる**ことになる。
     *
     * 必要になったら、**再生順を知っている `PlaybackController` 側**へ置く。
     */

    companion object {
        val Empty: PlaybackQueue = PlaybackQueue(tracks = emptyList(), currentIndex = 0)
    }
}
