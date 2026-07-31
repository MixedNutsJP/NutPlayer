package com.mixednuts.nutplayer.domain.repository

import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.Artist
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.flow.Flow

/** 差分同期の反映件数。 */
data class SyncSummary(
    val updatedCount: Int,
    val deletedCount: Int,
)

/**
 * ライブラリの取得口。
 *
 * observe 系はローカルキャッシュを購読するため、ネットワークの成否に関わらず
 * 即座に値を返す。サーバとの突き合わせは [sync] が担う。
 */
interface LibraryRepository {

    fun observeArtists(): Flow<List<Artist>>

    /** [albumArtist] が null なら全アルバム。 */
    fun observeAlbums(albumArtist: ArtistName?): Flow<List<Album>>

    fun observeTracks(albumId: AlbumId): Flow<List<Track>>

    suspend fun getTrack(id: TrackId): AppResult<Track>

    /** 前回同期以降の差分を取り込む。 */
    suspend fun sync(): AppResult<SyncSummary>

    /** ログアウト時にキャッシュを破棄する。 */
    suspend fun clearCache()
}
