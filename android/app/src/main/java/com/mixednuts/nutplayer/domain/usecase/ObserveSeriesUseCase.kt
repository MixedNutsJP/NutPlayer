package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.model.Series
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ObserveSeriesUseCase @Inject constructor(
    private val libraryRepository: LibraryRepository,
) {
    operator fun invoke(): Flow<List<Series>> = libraryRepository.observeSeries()
}
