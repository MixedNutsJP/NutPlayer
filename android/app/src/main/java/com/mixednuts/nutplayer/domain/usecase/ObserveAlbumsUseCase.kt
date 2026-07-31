package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ObserveAlbumsUseCase @Inject constructor(
    private val libraryRepository: LibraryRepository,
) {
    /** [albumArtist] が null なら全アルバムを返す。 */
    operator fun invoke(albumArtist: ArtistName? = null): Flow<List<Album>> =
        libraryRepository.observeAlbums(albumArtist)
}
