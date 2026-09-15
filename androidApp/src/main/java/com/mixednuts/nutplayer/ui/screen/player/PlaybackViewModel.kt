package com.mixednuts.nutplayer.ui.screen.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.CoverSize
import com.mixednuts.nutplayer.domain.model.PlaybackQueue
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.domain.playback.PlaybackMode
import com.mixednuts.nutplayer.domain.playback.PlaybackState
import com.mixednuts.nutplayer.domain.playback.QueueGroup
import com.mixednuts.nutplayer.playback.StreamUrlBuilder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 再生状態を画面間で共有する ViewModel。
 *
 * ミニプレーヤーと再生画面が同じ状態を見る必要があるため、Activity スコープで使う。
 */
@HiltViewModel
class PlaybackViewModel @Inject constructor(
    private val playbackController: PlaybackController,
    private val urlBuilder: StreamUrlBuilder,
) : ViewModel() {

    val state: StateFlow<PlaybackState> = playbackController.state
    val queue: StateFlow<PlaybackQueue> = playbackController.queue
    val mode: StateFlow<PlaybackMode> = playbackController.mode

    private val coverBaseState = MutableStateFlow<String?>(null)

    /** ジャケット URL の組み立てにはサーバ URL の読み出し（suspend）が要るため事前に解決する。 */
    val coverBase: StateFlow<String?> = coverBaseState.asStateFlow()

    init {
        viewModelScope.launch {
            urlBuilder.observeCoverBase().collect { coverBaseState.value = it }
        }
    }

    fun coverUrlOf(albumId: AlbumId, size: CoverSize = CoverSize.FULL): String? {
        val base = coverBaseState.value ?: return null
        return "$base/${albumId.value}?size=${size.parameter}"
    }

    fun coverUrlOf(album: Album): String? =
        if (album.hasArtwork) coverUrlOf(album.id) else null

    fun coverUrlOf(track: Track): String? =
        if (track.hasArtwork) coverUrlOf(track.albumId) else null

    fun toggle() {
        if (state.value is PlaybackState.Playing) {
            playbackController.pause()
        } else {
            playbackController.play()
        }
    }

    fun skipToNext() = playbackController.skipToNext()

    fun skipToPrevious() = playbackController.skipToPrevious()

    /** キューの [index] 曲目へ飛ぶ（docs/adr/0062 決定5）。キューの一覧から呼ぶ。 */
    fun skipTo(index: Int) = playbackController.skipTo(index)

    /** キューの見出しに出すジャケット。画像を持たないアルバムは取りに行かない。 */
    fun coverUrlOf(group: QueueGroup): String? =
        if (group.hasArtwork) coverUrlOf(group.albumId, CoverSize.THUMBNAIL) else null

    fun seekTo(positionMs: Long) = playbackController.seekTo(positionMs)

    /** タップのたびに次のモードへ。トグルではなく巡回（docs/adr/0019 決定2）。 */
    fun cycleMode() = playbackController.setMode(mode.value.next())

    /**
     * 再生を止めてキューを捨てる。
     *
     * ミニプレイヤーを右スワイプしたときの動作（docs/adr/0023）。
     * 状態が [PlaybackState.Idle] へ落ちることでバーが消える。
     * **「止める」と「消す」を別々に持たない**ため、専用の表示フラグは作らない。
     */
    fun stopAndClear() {
        viewModelScope.launch { playbackController.stopAndClear() }
    }
}
