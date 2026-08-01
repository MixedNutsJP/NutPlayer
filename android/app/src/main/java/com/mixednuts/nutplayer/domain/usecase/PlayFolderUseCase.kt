package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * フォルダの曲をキューに載せる。`PlayAlbumUseCase` と同じ形。
 * **再生の起点はこの層に一本化する。**
 *
 * 曲をタップしたとき1曲だけ再生すると次が続かず、
 * ファイルブラウザとしての期待に反する（docs/03 §6）。
 */
class PlayFolderUseCase @Inject constructor(
    private val repository: LibraryRepository,
    private val playbackController: PlaybackController,
) {
    suspend operator fun invoke(path: String, startAt: TrackId? = null): AppResult<Unit> {
        val tracks = repository.observeFolderTree().first().tracksUnder(path)
        if (tracks.isEmpty()) {
            return AppResult.Failure(AppError.NotFound("folder $path"))
        }
        val startIndex = startAt
            ?.let { target -> tracks.indexOfFirst { it.id == target } }
            ?.takeIf { it >= 0 }
            ?: 0
        playbackController.setQueue(tracks, startIndex)
        return AppResult.Success(Unit)
    }
}
