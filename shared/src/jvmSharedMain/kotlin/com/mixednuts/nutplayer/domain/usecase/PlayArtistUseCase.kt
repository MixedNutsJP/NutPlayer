package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.model.AlbumFilter
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.playback.QueueStarter
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * アーティストの曲をまとめてキューに載せる。
 * `PlayAlbumUseCase` / `PlayFolderUseCase` と同じ形（→ [ADR-0058](../../../../../../../../docs/adr/0058-start-playback-from-the-level-above.md)）。
 *
 * **並びは画面と同じにする。** アルバムを一覧の順に辿り、その中は収録順。
 * `observeAllTracks()` から `albumArtist` で絞ると1回で済むが、
 * **どの順に並ぶかがリポジトリ任せ**になり、画面に出ている順と食い違いうる。
 * 「上から順に鳴る」ことは利用者が目で確かめられる約束なので、そちらを優先する。
 *
 * 集約は ALBUMARTIST（→ [ADR-0003](../../../../../../../../docs/adr/0003-aggregate-by-albumartist.md)）。
 * 一覧の見出しと同じ単位で鳴る。
 */
class PlayArtistUseCase @Inject constructor(
    private val repository: LibraryRepository,
    private val queueStarter: QueueStarter,
) {
    /** [shuffled] のときは、そのアーティストの全曲から無作為に始める。 */
    suspend operator fun invoke(
        artist: ArtistName,
        shuffled: Boolean = false,
    ): AppResult<Unit> {
        val albums = repository.observeAlbums(AlbumFilter.ByArtist(artist)).first()
        val tracks = albums.flatMap { repository.observeTracks(it.id).first() }

        if (tracks.isEmpty()) {
            return AppResult.Failure(AppError.NotFound("artist ${artist.value}"))
        }

        // 先頭から。**どこから始めるか**の判断は QueueStarter に閉じている。
        queueStarter.start(tracks, startIndex = 0, shuffled = shuffled)
        return AppResult.Success(Unit)
    }
}
