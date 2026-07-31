package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** アルバム収録曲をディスク・トラック順で購読する。 */
class GetAlbumDetailUseCase @Inject constructor(
    private val libraryRepository: LibraryRepository,
) {
    operator fun invoke(albumId: AlbumId): Flow<List<Track>> =
        libraryRepository.observeTracks(albumId)
}
