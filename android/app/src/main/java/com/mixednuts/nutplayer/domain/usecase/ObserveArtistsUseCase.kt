package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.model.Artist
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ObserveArtistsUseCase @Inject constructor(
    private val libraryRepository: LibraryRepository,
) {
    operator fun invoke(): Flow<List<Artist>> = libraryRepository.observeArtists()
}
