package com.mixednuts.nutplayer.domain.repository

import com.mixednuts.nutplayer.domain.folder.FolderTree
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumFilter
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.Artist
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

    /** 第1階層フォルダの集約（docs/adr/0011）。 */
    /**
     * `rel_path` から組んだフォルダツリー（docs/adr/0018）。
     * サーバが未対応の版では空になる。
     */
    fun observeFolderTree(): Flow<FolderTree>

    fun observeArtists(): Flow<List<Artist>>

    /** 絞り込みは [AlbumFilter] で受ける。nullable を並べない（docs/06 §1.5）。 */
    fun observeAlbums(filter: AlbumFilter): Flow<List<Album>>

    fun observeTracks(albumId: AlbumId): Flow<List<Track>>

    /**
     * 全曲。**M3U の照合とフォルダツリーの組み立てに使う**。
     * 実測 2,035 曲なので、まとめて読んでも問題にならない。
     */
    fun observeAllTracks(): Flow<List<Track>>

    suspend fun getTrack(id: TrackId): AppResult<Track>

    /** 前回同期以降の差分を取り込む。 */
    suspend fun sync(): AppResult<SyncSummary>

    /** ログアウト時にキャッシュを破棄する。 */
    suspend fun clearCache()
}
