package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.playback.QueueStarter
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * アルバムを再生キューに載せる。
 *
 * 再生の起点はここに一本化する。ViewModel から PlaybackController を直接
 * 触らせないことで、「キューの組み立て方」がひとつに定まる。
 */
class PlayAlbumUseCase @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val queueStarter: QueueStarter,
) {
    /**
     * [startAt] を省略するとアルバムの先頭から再生する。
     * [shuffled] のときは [startAt] を無視し、無作為な曲から始める。
     */
    suspend operator fun invoke(
        albumId: AlbumId,
        startAt: TrackId? = null,
        shuffled: Boolean = false,
    ): AppResult<Unit> {
        val tracks = libraryRepository.observeTracks(albumId).first()
        if (tracks.isEmpty()) {
            return AppResult.Failure(AppError.NotFound("album ${albumId.value}"))
        }
        val startIndex = startAt
            ?.let { target -> tracks.indexOfFirst { it.id == target } }
            ?.takeIf { it >= 0 }
            ?: 0
        queueStarter.start(tracks, startIndex, shuffled)
        return AppResult.Success(Unit)
    }
}
