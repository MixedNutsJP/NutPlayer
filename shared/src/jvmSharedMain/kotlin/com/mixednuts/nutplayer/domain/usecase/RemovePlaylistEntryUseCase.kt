package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.repository.PlaylistRepository
import javax.inject.Inject

class RemovePlaylistEntryUseCase @Inject constructor(
    private val repository: PlaylistRepository,
) {
    suspend operator fun invoke(id: PlaylistId, position: Int) =
        repository.removeEntry(id, position)
}
