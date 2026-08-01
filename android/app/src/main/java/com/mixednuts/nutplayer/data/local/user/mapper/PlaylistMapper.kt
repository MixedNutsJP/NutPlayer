package com.mixednuts.nutplayer.data.local.user.mapper

import com.mixednuts.nutplayer.data.local.user.dao.PlaylistSummaryProjection
import com.mixednuts.nutplayer.data.local.user.entity.PlaylistEntity
import com.mixednuts.nutplayer.data.local.user.entity.PlaylistEntryEntity
import com.mixednuts.nutplayer.domain.model.Playlist
import com.mixednuts.nutplayer.domain.model.PlaylistEntry
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.PlaylistSummary
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import javax.inject.Inject

/**
 * ユーザー DB の行と、キャッシュ DB から引いた曲を突き合わせる。
 *
 * **DB をまたぐので JOIN が書けない**（docs/adr/0016）。
 * 突き合わせは Kotlin 側で行い、解決できなかった曲は `track = null` のまま残す。
 */
class PlaylistMapper @Inject constructor() {

    fun toDomain(
        playlist: PlaylistEntity,
        entries: List<PlaylistEntryEntity>,
        tracksById: Map<Long, Track>,
    ): Playlist = Playlist(
        id = PlaylistId(playlist.id),
        name = playlist.name,
        entries = entries.map { entry ->
            PlaylistEntry(
                position = entry.position,
                trackId = TrackId(entry.trackId),
                titleSnapshot = entry.titleSnapshot,
                track = tracksById[entry.trackId],
            )
        },
    )

    fun toSummaries(rows: List<PlaylistSummaryProjection>): List<PlaylistSummary> =
        rows.map { PlaylistSummary(PlaylistId(it.id), it.name, it.trackCount) }

    fun toEntries(playlistId: Long, tracks: List<Track>): List<PlaylistEntryEntity> =
        tracks.mapIndexed { index, track ->
            PlaylistEntryEntity(
                playlistId = playlistId,
                // 実際の位置は DAO が末尾へ詰め直す。ここでは相対順だけ渡す。
                position = index,
                trackId = track.id.value,
                titleSnapshot = track.title,
            )
        }
}
