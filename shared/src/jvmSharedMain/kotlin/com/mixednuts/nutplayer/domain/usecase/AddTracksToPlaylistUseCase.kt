package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.repository.PlaylistRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * 曲をプレイリストへ足す。**曲単位とアルバム単位をこれ1本で受ける。**
 *
 * 導線は4か所（アルバム詳細のトラック行 / アルバム全曲 / プレイヤー / フォルダ全曲）
 * あるが、どれも「Track の列を末尾に足す」だけなので分ける理由がない。
 */
class AddTracksToPlaylistUseCase @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val libraryRepository: LibraryRepository,
) {
    suspend operator fun invoke(id: PlaylistId, tracks: List<Track>) {
        playlistRepository.addTracks(id, tracks)
    }

    /** アルバム全曲。ディスク・トラック順は Repository の並びに従う。 */
    suspend fun album(id: PlaylistId, albumId: AlbumId) {
        invoke(id, libraryRepository.observeTracks(albumId).first())
    }
}
