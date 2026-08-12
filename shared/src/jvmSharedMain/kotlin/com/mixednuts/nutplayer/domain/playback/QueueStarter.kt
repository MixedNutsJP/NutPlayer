package com.mixednuts.nutplayer.domain.playback

import com.mixednuts.nutplayer.domain.model.Track
import javax.inject.Inject
import kotlin.random.Random

/**
 * キューの載せ方。
 *
 * 「シャッフル再生」は ①シャッフルを ON にし ②**開始曲も無作為に選ぶ** の2つが要る。
 * これを `PlayAlbumUseCase` / `PlayPlaylistUseCase` / `PlayFolderUseCase` に
 * 複製せず、ここに閉じる。**再生の起点は各 UseCase のままで、
 * 「どこから始めるか」の判断だけを集めている。**
 */
class QueueStarter @Inject constructor(
    private val controller: PlaybackController,
    /** 開始位置をテストで固定できるよう注入する。 */
    private val random: Random,
) {

    /**
     * [tracks] をキューに載せて再生を始める。
     *
     * [shuffled] のときは [startIndex] を無視し、無作為な曲から始める。
     * **リピートの段は変えない。** 1曲リピート中にシャッフル再生を押せば
     * 1曲リピートのままシャッフルが載る（利用者が明示的に選んだ設定を勝手に外さない）。
     */
    suspend fun start(tracks: List<Track>, startIndex: Int, shuffled: Boolean) {
        if (tracks.isEmpty()) return

        if (!shuffled) {
            controller.setQueue(tracks, startIndex)
            return
        }
        controller.setMode(controller.mode.value.withShuffle(true))
        controller.setQueue(tracks, random.nextInt(tracks.size))
    }
}
