package com.mixednuts.nutplayer.repository

import com.mixednuts.nutplayer.domain.folder.FolderTree
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumFilter
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.Artist
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.repository.SyncSummary
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.remote.ErrorMapper
import com.mixednuts.nutplayer.remote.api.NutPlayerApi
import com.mixednuts.nutplayer.remote.mapper.TrackDomainMapper
import com.mixednuts.nutplayer.remote.runCatchingApi
import kotlinx.coroutines.flow.Flow

/**
 * サーバから取ったトラックをメモリに置く [LibraryRepository]（docs/adr/0042）。
 *
 * **Room を持たない環境向け。** Android 版（`LibraryRepositoryImpl`）は
 * Room に書いて `GROUP BY` で集約し、再起動をまたいでキャッシュを保つ。
 * こちらは起動のたびに同期し直す。
 *
 * 1,967 曲の取得は実測で 2 リクエスト・1秒強（接続が温まっていれば）。
 * **毎回取り直しても待てる**ので、まず永続キャッシュ無しで成立させる。
 */
class ServerLibraryRepository(
    private val api: NutPlayerApi,
    private val mapper: TrackDomainMapper,
    private val errorMapper: ErrorMapper,
    private val library: InMemoryLibrary = InMemoryLibrary(),
) : LibraryRepository {

    override fun observeFolderTree(): Flow<FolderTree> = library.observeFolderTree()

    override fun observeArtists(): Flow<List<Artist>> = library.observeArtists()

    override fun observeAlbums(filter: AlbumFilter): Flow<List<Album>> = library.observeAlbums(filter)

    override fun observeTracks(albumId: AlbumId): Flow<List<Track>> = library.observeTracks(albumId)

    override fun observeAllTracks(): Flow<List<Track>> = library.observeAllTracks()

    override suspend fun getTrack(id: TrackId): AppResult<Track> {
        library.find(id)?.let { return AppResult.Success(it) }
        // 手元に無ければ問い合わせる。同期の取りこぼしや、まだ同期していない場合。
        return errorMapper.runCatchingApi { mapper.toDomain(api.getTrack(id.value)) }
    }

    /**
     * 全件を取り直す。
     *
     * **ページ送りは `since=next_since` で進める。** `offset` で送ると
     * ページング中の更新で取りこぼす（docs/04-api-design.md）。
     */
    override suspend fun sync(): AppResult<SyncSummary> = errorMapper.runCatchingApi {
        val collected = fetchPages(since = null, page = 1, into = Collected())
        library.replaceAll(collected.tracks)
        SyncSummary(updatedCount = collected.tracks.size, deletedCount = collected.deletedIds.size)
    }

    /**
     * 可変の集計変数を持たないよう再帰で書く（Android 版の `fetchPages` と同じ形）。
     * 深さは [MAX_PAGES] が上限。
     */
    private tailrec suspend fun fetchPages(since: String?, page: Int, into: Collected): Collected {
        if (page > MAX_PAGES) return into

        val response = api.sync(since = since, limit = PAGE_SIZE)
        val next = Collected(
            tracks = into.tracks + mapper.toDomain(response.tracks),
            deletedIds = into.deletedIds + response.deletedIds,
        )
        if (!response.hasMore) return next
        return fetchPages(response.nextSince, page + 1, next)
    }

    override suspend fun clearCache() {
        library.clear()
    }

    private data class Collected(
        val tracks: List<Track> = emptyList(),
        val deletedIds: Set<Long> = emptySet(),
    )

    private companion object {

        /**
         * 1ページの件数。**1000 を超えると 400 が返る**
         * （docs/04-api-design.md、2026-08-12 実測）。
         */
        const val PAGE_SIZE = 1_000

        /** 暴走よけ。1,967 曲なら 2 ページで終わる。 */
        const val MAX_PAGES = 50
    }
}
