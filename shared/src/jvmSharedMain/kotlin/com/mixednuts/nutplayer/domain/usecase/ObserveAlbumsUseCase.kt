package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumFilter
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ObserveAlbumsUseCase @Inject constructor(
    private val libraryRepository: LibraryRepository,
) {
    operator fun invoke(filter: AlbumFilter = AlbumFilter.All): Flow<List<Album>> =
        libraryRepository.observeAlbums(filter)
}
