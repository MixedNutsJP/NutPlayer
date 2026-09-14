package com.mixednuts.nutplayer.domain.playback

import com.mixednuts.nutplayer.domain.model.PlaybackQueue
import com.mixednuts.nutplayer.domain.model.Track
import kotlinx.coroutines.flow.StateFlow

/**
 * 再生操作の契約。
 *
 * domain は Android に依存しないため、Media3 を使う実装（playback 層の
 * PlaybackConnection）はこのインターフェース越しに使う。UseCase が
 * 具象クラスを知らずに済み、テストでも差し替えられる。
 */
interface PlaybackController {

    val state: StateFlow<PlaybackState>

    val queue: StateFlow<PlaybackQueue>

    /**
     * シャッフルとリピートの組。
     *
     * 接続が済むまでは保存値、接続後は player の実値を流す。
     * **player を正とすることで、通知や Bluetooth からの変更も同じ経路で拾える**
     * （docs/adr/0019 決定3）。
     */
    val mode: StateFlow<PlaybackMode>

    /** キューを差し替えて [startIndex] から再生を開始する。 */
    suspend fun setQueue(tracks: List<Track>, startIndex: Int)

    fun play()

    fun pause()

    fun seekTo(positionMs: Long)

    fun skipToNext()

    fun skipToPrevious()

    /**
     * キューの [index] 曲目へ飛ぶ（docs/adr/0062 決定5）。
     *
     * [index] は [queue] の `tracks` の添字、つまり `PlaybackQueue.currentIndex` と
     * 同じ数え方。**再生順の添字ではない。** シャッフル中は並びと再生順が食い違うが、
     * 画面が見せているのは並びの方なので、押された行の位置をそのまま渡せる。
     *
     * 範囲外は**黙って無視する。** キューが差し替わった直後の取り残しで落ちない。
     */
    fun skipTo(index: Int)

    fun setMode(mode: PlaybackMode)

    /** ログアウト時に再生を止めてキューを捨てる。 */
    suspend fun stopAndClear()
}
