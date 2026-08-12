package com.mixednuts.nutplayer.domain.repository

import com.mixednuts.nutplayer.domain.playback.PlaybackMode
import kotlinx.coroutines.flow.Flow

/**
 * 再生モードの保管。
 *
 * [AppSettings] に混ぜないのは、これが**アプリ設定ではなく再生の状態**だから
 * （docs/02-basic-design.md §8）。混ぜると、モードを変えるたびに
 * 設定画面が購読している Flow が再発火する。
 */
interface PlaybackModeRepository {

    fun observe(): Flow<PlaybackMode>

    suspend fun save(mode: PlaybackMode)
}
