package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.playback.QueueStarter
import com.mixednuts.nutplayer.domain.repository.PlaylistRepository
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * プレイリストをキューに載せる。`PlayAlbumUseCase` と同じ形にしてある。
 * **再生の起点はこの層に一本化する。** ViewModel から PlaybackController を触らせない。
 */
class PlayPlaylistUseCase @Inject constructor(
    private val repository: PlaylistRepository,
    private val queueStarter: QueueStarter,
) {
    /**
     * [startAtPosition] はプレイリスト上の位置。
     *
     * **ライブラリで解決できない曲はキューに載らない**ので、
     * 位置をそのまま添字に使えない。解決済みの列の中での位置に読み替える。
     *
     * [shuffled] のときは [startAtPosition] を無視し、無作為な曲から始める。
     */
    suspend operator fun invoke(
        id: PlaylistId,
        startAtPosition: Int = 0,
        shuffled: Boolean = false,
    ): AppResult<Unit> {
        val playlist = repository.observePlaylist(id).first()
            ?: return AppResult.Failure(AppError.NotFound("playlist ${id.value}"))

        val playable = playlist.entries.filter { it.isPlayable }
        if (playable.isEmpty()) {
            return AppResult.Failure(AppError.NotFound("playable tracks in ${playlist.name}"))
        }
        val startIndex = playable
            .indexOfFirst { it.position >= startAtPosition }
            .takeIf { it >= 0 }
            ?: 0

        queueStarter.start(playable.mapNotNull { it.track }, startIndex, shuffled)
        return AppResult.Success(Unit)
    }
}
