package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.repository.PlaylistRepository
import javax.inject.Inject

class MovePlaylistEntryUseCase @Inject constructor(
    private val repository: PlaylistRepository,
) {
    suspend operator fun invoke(id: PlaylistId, from: Int, to: Int) =
        repository.move(id, from, to)
}
