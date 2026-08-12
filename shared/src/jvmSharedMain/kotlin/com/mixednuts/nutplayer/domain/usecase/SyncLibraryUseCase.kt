package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.repository.SyncSummary
import com.mixednuts.nutplayer.domain.result.AppResult
import javax.inject.Inject

class SyncLibraryUseCase @Inject constructor(
    private val libraryRepository: LibraryRepository,
) {
    suspend operator fun invoke(): AppResult<SyncSummary> = libraryRepository.sync()
}
