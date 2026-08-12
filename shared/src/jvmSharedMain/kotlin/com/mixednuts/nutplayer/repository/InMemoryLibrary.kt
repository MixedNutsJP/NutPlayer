package com.mixednuts.nutplayer.repository

import com.mixednuts.nutplayer.domain.folder.FolderTree
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumFilter
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.Artist
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

/**
 * トラックの集まりから、一覧に出す形を導出する（docs/adr/0042）。
 *
 * **トラックが単一の真実で、アルバムとアーティストはその集約から導出される**
 * （docs/05-data-model.md §1）。Android 版はこの集約を Room の `GROUP BY` で行うが、
 * Room を持たない環境ではメモリ上で同じことをする。
 *
 * 実測 1,967 曲。全件をメモリに置いても数 MB で、集約も一瞬で終わる。
 * **Windows 版に Room を入れない**判断の根拠がこれ。
 *
 * 供給元は問わない。フェイクのサンプルでも、サーバから取ったものでもよい。
 */
class InMemoryLibrary(initial: List<Track> = emptyList()) {

    private val _tracks = MutableStateFlow(initial)

    val tracks: StateFlow<List<Track>> = _tracks.asStateFlow()

    /** 全件を入れ替える。初回同期で使う。 */
    fun replaceAll(tracks: List<Track>) {
        _tracks.value = tracks
    }

    /**
     * 差分を反映する。**更新は id で置き換え、削除は取り除く。**
     *
     * サーバは `updated_at` 昇順で返すので、同じ id が複数回来ることはない
     * （docs/04-api-design.md）。それでも id で畳んでおけば、来ても壊れない。
     */
    fun apply(updated: List<Track>, deletedIds: Set<TrackId>) {
        val byId = _tracks.value.associateByTo(LinkedHashMap()) { it.id }
        deletedIds.forEach(byId::remove)
        updated.forEach { byId[it.id] = it }
        _tracks.value = byId.values.toList()
    }

    fun clear() {
        _tracks.value = emptyList()
    }

    fun find(id: TrackId): Track? = _tracks.value.firstOrNull { it.id == id }

    // ---- 導出 ----

    /**
     * アーティストは **ALBUMARTIST で集約する**（docs/adr/0003）。
     * ARTIST で集約すると声優の連名が1アーティストとして並ぶ。
     */
    fun observeArtists(): Flow<List<Artist>> = _tracks.map { all ->
        all.groupBy { it.albumArtist }
            .map { (name, group) ->
                Artist(
                    name = name,
                    series = group.first().series,
                    albumCount = group.map { it.albumId }.distinct().size,
                    trackCount = group.size,
                )
            }
            .sortedBy { it.name.value }
    }

    fun observeAlbums(filter: AlbumFilter): Flow<List<Album>> = _tracks.map { all ->
        all.filter { track ->
            when (filter) {
                AlbumFilter.All -> true
                is AlbumFilter.ByArtist -> track.albumArtist == filter.artist
            }
        }
            .groupBy { it.albumId }
            .map { (id, group) ->
                val head = group.first()
                Album(
                    id = id,
                    title = head.albumTitle,
                    albumArtist = head.albumArtist,
                    series = head.series,
                    // Track が年を持たないので出せない。DTO にはあるが domain へ通していない。
                    year = null,
                    trackCount = group.size,
                    discCount = group.mapNotNull { it.discNumber }.distinct().size.coerceAtLeast(1),
                    hasArtwork = group.any { it.hasArtwork },
                    isHighResolution = group.any { it.quality.isHighResolution },
                )
            }
            .sortedWith(compareBy({ it.albumArtist.value }, { it.title }))
    }

    fun observeTracks(albumId: AlbumId): Flow<List<Track>> = _tracks.map { all ->
        all.filter { it.albumId == albumId }
            .sortedWith(compareBy({ it.discNumber ?: 1 }, { it.trackNumber ?: 0 }))
    }

    fun observeAllTracks(): Flow<List<Track>> = _tracks

    fun observeFolderTree(): Flow<FolderTree> = _tracks.map(::FolderTree)
}
