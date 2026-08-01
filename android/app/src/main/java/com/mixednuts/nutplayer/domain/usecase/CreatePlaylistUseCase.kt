package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.repository.PlaylistRepository
import javax.inject.Inject

/**
 * 作成。**同名は上書きせず `(2)` を付ける**（docs/adr/0015）。
 * 名前の重複解決は Repository が担う。
 */
class CreatePlaylistUseCase @Inject constructor(
    private val repository: PlaylistRepository,
) {
    suspend operator fun invoke(name: String): PlaylistId =
        repository.create(name.trim().ifBlank { DEFAULT_NAME })

    private companion object {
        const val DEFAULT_NAME = "新しいプレイリスト"
    }
}
