package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.repository.PlaylistRepository
import javax.inject.Inject

class RenamePlaylistUseCase @Inject constructor(
    private val repository: PlaylistRepository,
) {
    /** 空白だけの名前は無視する。誤操作で名前が消えるのを防ぐ。 */
    suspend operator fun invoke(id: PlaylistId, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        repository.rename(id, trimmed)
    }
}
