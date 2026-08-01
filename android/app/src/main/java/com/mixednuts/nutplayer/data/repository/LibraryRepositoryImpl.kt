package com.mixednuts.nutplayer.data.repository

import com.mixednuts.nutplayer.data.local.dao.SyncStateDao
import com.mixednuts.nutplayer.data.local.dao.TrackDao
import com.mixednuts.nutplayer.data.local.mapper.AlbumProjectionMapper
import com.mixednuts.nutplayer.data.local.mapper.ArtistProjectionMapper
import com.mixednuts.nutplayer.data.local.mapper.SeriesProjectionMapper
import com.mixednuts.nutplayer.data.local.mapper.TrackEntityMapper
import com.mixednuts.nutplayer.data.preference.SettingsDataStore
import com.mixednuts.nutplayer.data.remote.ErrorMapper
import com.mixednuts.nutplayer.data.remote.api.NutPlayerApi
import com.mixednuts.nutplayer.data.remote.mapper.TrackDtoMapper
import com.mixednuts.nutplayer.data.remote.runCatchingApi
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumFilter
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.Artist
import com.mixednuts.nutplayer.domain.model.Series
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.repository.SyncSummary
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LibraryRepositoryImpl @Inject constructor(
    private val api: NutPlayerApi,
    private val trackDao: TrackDao,
    private val syncStateDao: SyncStateDao,
    private val dtoMapper: TrackDtoMapper,
    private val entityMapper: TrackEntityMapper,
    private val albumMapper: AlbumProjectionMapper,
    private val artistMapper: ArtistProjectionMapper,
    private val seriesMapper: SeriesProjectionMapper,
    private val settings: SettingsDataStore,
    private val errorMapper: ErrorMapper,
) : LibraryRepository {

    override fun observeSeries(): Flow<List<Series>> =
        trackDao.observeSeries().map(seriesMapper::toDomain)

    override fun observeArtists(): Flow<List<Artist>> =
        trackDao.observeArtists().map(artistMapper::toDomain)

    /**
     * DAO は nullable 2引数で受ける。SQL の `(:p IS NULL OR col = :p)` という都合を
     * domain へ漏らさないため、翻訳はここで行う（docs/03 §3.6）。
     */
    override fun observeAlbums(filter: AlbumFilter): Flow<List<Album>> {
        val albumArtist = when (filter) {
            is AlbumFilter.ByArtist -> filter.artist.value
            AlbumFilter.All, is AlbumFilter.BySeries -> null
        }
        val series = when (filter) {
            is AlbumFilter.BySeries -> filter.series.value
            AlbumFilter.All, is AlbumFilter.ByArtist -> null
        }
        return trackDao.observeAlbums(albumArtist, series).map(albumMapper::toDomain)
    }

    override fun observeTracks(albumId: AlbumId): Flow<List<Track>> =
        trackDao.observeByAlbum(albumId.value).map(entityMapper::toDomain)

    override fun observeAllTracks(): Flow<List<Track>> =
        trackDao.observeAll().map { entities -> entities.map(entityMapper::toDomain) }

    override suspend fun getTrack(id: TrackId): AppResult<Track> {
        val cached = trackDao.findById(id.value)
        if (cached != null) {
            return AppResult.Success(entityMapper.toDomain(cached))
        }
        return errorMapper.runCatchingApi {
            val entity = dtoMapper.toEntity(api.getTrack(id.value))
            trackDao.upsertAll(listOf(entity))
            entityMapper.toDomain(entity)
        }
    }

    /**
     * 差分同期。has_more が false になるまでページングする。
     * server_time はサーバが返した値をそのまま保存する（端末時計を信用しない）。
     */
    override suspend fun sync(): AppResult<SyncSummary> = errorMapper.runCatchingApi {
        // カーソルはキャッシュ DB から読む。DataStore に置くと、
        // キャッシュが破棄されてもカーソルだけ生き残り、差分同期が空振りする
        // （SyncStateEntity の KDoc に実機での壊れ方を記録した）。
        val initial = SyncProgress(cursor = syncStateDao.readCursor())
        val result = fetchPages(initial, remainingPages = MAX_PAGES)

        // 次回の since はサーバが返した server_time。端末時計は使わない。
        result.serverTime?.let { syncStateDao.writeCursor(it) }
        SyncSummary(updatedCount = result.updatedCount, deletedCount = result.deletedCount)
    }

    /**
     * ページ送りは next_since で進める。offset だとページング中の更新で取りこぼす。
     *
     * 可変の集計変数を持たないよう再帰で書いている。深さは [MAX_PAGES] が上限。
     */
    private suspend fun fetchPages(progress: SyncProgress, remainingPages: Int): SyncProgress {
        if (remainingPages <= 0) return progress

        val response = api.sync(since = progress.cursor, limit = PAGE_SIZE)
        if (response.tracks.isNotEmpty()) {
            trackDao.upsertAll(dtoMapper.toEntities(response.tracks))
        }
        if (response.deletedIds.isNotEmpty()) {
            trackDao.deleteByIds(response.deletedIds)
        }

        val applied = progress.copy(
            serverTime = response.serverTime,
            updatedCount = progress.updatedCount + response.tracks.size,
            deletedCount = progress.deletedCount + response.deletedIds.size,
        )

        val next = response.nextSince
        // next_since が無い、または進んでいない場合は打ち切る。
        // サーバの不備で無限ループに陥らせない。
        val shouldContinue = response.hasMore && next != null && next != progress.cursor
        return if (shouldContinue) {
            fetchPages(applied.copy(cursor = next), remainingPages - 1)
        } else {
            applied
        }
    }

    private data class SyncProgress(
        val cursor: String?,
        val serverTime: String? = null,
        val updatedCount: Int = 0,
        val deletedCount: Int = 0,
    )

    /** キャッシュを空にする。**カーソルも同じ DB にあるので一緒に消える。** */
    override suspend fun clearCache() {
        trackDao.deleteAll()
        syncStateDao.clear()
    }

    private companion object {
        const val PAGE_SIZE = 1_000

        /** 想定 2,035 曲に対して十分な上限。無限ループの保険。 */
        const val MAX_PAGES = 50
    }
}
