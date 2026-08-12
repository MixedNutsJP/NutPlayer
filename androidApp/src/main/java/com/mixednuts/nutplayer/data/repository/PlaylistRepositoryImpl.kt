package com.mixednuts.nutplayer.data.repository

import com.mixednuts.nutplayer.data.local.dao.TrackDao
import com.mixednuts.nutplayer.data.local.mapper.TrackEntityMapper
import com.mixednuts.nutplayer.data.local.user.dao.PlaylistDao
import com.mixednuts.nutplayer.data.local.user.entity.PlaylistEntity
import com.mixednuts.nutplayer.data.local.user.entity.PlaylistEntryEntity
import com.mixednuts.nutplayer.data.local.user.mapper.PlaylistMapper
import com.mixednuts.nutplayer.domain.model.Playlist
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.PlaylistSummary
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.repository.PlaylistRepository
import com.mixednuts.nutplayer.domain.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * プレイリストの実装。**2つの DB をまたぐ**（docs/adr/0016）。
 *
 * - [playlistDao] … ユーザー DB。プレイリストの構造
 * - [trackDao] … キャッシュ DB。曲の実体
 *
 * SQL の JOIN が書けないため、突き合わせは Kotlin 側で行う。
 * プレイリストは高々数百曲なのでコストは無視できる。
 */
@Singleton
class PlaylistRepositoryImpl @Inject constructor(
    private val playlistDao: PlaylistDao,
    private val trackDao: TrackDao,
    private val playlistMapper: PlaylistMapper,
    private val trackMapper: TrackEntityMapper,
    private val clock: Clock,
) : PlaylistRepository {

    override fun observePlaylists(): Flow<List<PlaylistSummary>> =
        playlistDao.observeSummaries().map(playlistMapper::toSummaries)

    @Suppress("OPT_IN_USAGE") // flatMapLatest
    override fun observePlaylist(id: PlaylistId): Flow<Playlist?> =
        playlistDao.observePlaylist(id.value).flatMapLatest { entity ->
            if (entity == null) {
                kotlinx.coroutines.flow.flowOf(null)
            } else {
                playlistDao.observeEntries(id.value).map { entries ->
                    playlistMapper.toDomain(entity, entries, resolve(entries))
                }
            }
        }

    override suspend fun create(name: String): PlaylistId {
        val now = clock.nowEpochMs()
        val id = playlistDao.insert(
            PlaylistEntity(name = uniqueName(name), createdAtEpochMs = now, updatedAtEpochMs = now),
        )
        return PlaylistId(id)
    }

    override suspend fun rename(id: PlaylistId, name: String) {
        playlistDao.updateName(id.value, uniqueName(name), clock.nowEpochMs())
    }

    override suspend fun delete(id: PlaylistId) {
        playlistDao.delete(id.value)
    }

    override suspend fun addTracks(id: PlaylistId, tracks: List<Track>) {
        if (tracks.isEmpty()) return
        playlistDao.appendEntries(
            playlistId = id.value,
            newEntries = playlistMapper.toEntries(id.value, tracks),
            updatedAt = clock.nowEpochMs(),
        )
    }

    override suspend fun removeEntry(id: PlaylistId, position: Int) {
        playlistDao.removeEntry(id.value, position, clock.nowEpochMs())
    }

    override suspend fun move(id: PlaylistId, from: Int, to: Int) {
        if (from == to) return
        playlistDao.move(id.value, from, to, clock.nowEpochMs())
    }

    /** キャッシュ DB から曲を引く。居なければ写像に入らず、行は `track = null` になる。 */
    private suspend fun resolve(entries: List<PlaylistEntryEntity>): Map<Long, Track> {
        if (entries.isEmpty()) return emptyMap()
        val ids = entries.map { it.trackId }.distinct()
        return trackDao.findByIds(ids).associate { it.id to trackMapper.toDomain(it) }
    }

    /**
     * 同名があれば `(2)` `(3)` … を付ける。**上書きしない**（docs/adr/0015）。
     *
     * インポートで既存と衝突したときにも効く。
     */
    private suspend fun uniqueName(desired: String): String {
        val taken = playlistDao.allNames().toSet()
        if (desired !in taken) return desired
        return generateSequence(2) { it + 1 }
            .map { "$desired ($it)" }
            .first { it !in taken }
    }
}
