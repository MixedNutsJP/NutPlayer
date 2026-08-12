package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.domain.model.Playlist
import com.mixednuts.nutplayer.domain.model.PlaylistEntry
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.PlaylistSummary
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.playlist.moveItem
import com.mixednuts.nutplayer.domain.repository.PlaylistRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.util.concurrent.atomic.AtomicLong

/**
 * Windows 版のプレイリストの保持（docs/adr/0055）。
 *
 * Android は Room（docs/adr/0016）だが、こちらは JSON へ置く。
 * **持たせている性質は同じ**（[StoredPlaylists] の表）。
 *
 * ## 曲の解決を保存側に持ち込まない
 *
 * 保存するのは曲の id と曲名の控えだけで、`Track` の実体は
 * **ライブラリ側の流れと合成して**作る（[tracks]）。
 * こうすると、ライブラリを同期し直したときに解決済みの曲が勝手に付き直る。
 *
 * ライブラリに居ない曲も**行は消さない**（docs/08 §1.3）。
 * 黙って減るより、減ったことが見えるほうがよい。
 */
class DesktopPlaylistRepository(
    private val store: PlaylistStore,
    /** ライブラリの全曲。同期のたびに流れてくる。 */
    private val tracks: Flow<List<Track>>,
) : PlaylistRepository {

    private val stored = MutableStateFlow(store.read())

    /**
     * 次に配る ID。**保存済みの最大値の次から始める。**
     * 1 から始めると、消したプレイリストの ID を再利用してしまう。
     */
    private val nextId = AtomicLong(
        (stored.value.playlists.maxOfOrNull { it.id } ?: 0L) + 1L,
    )

    private val byId: Flow<Map<TrackId, Track>> =
        tracks.map { list -> list.associateBy { it.id } }

    override fun observePlaylists(): Flow<List<PlaylistSummary>> =
        stored.asStateFlow().map { current ->
            current.playlists.map {
                PlaylistSummary(PlaylistId(it.id), it.name, it.entries.size)
            }
        }

    override fun observePlaylist(id: PlaylistId): Flow<Playlist?> =
        combine(stored.asStateFlow(), byId) { current, library ->
            current.playlists.firstOrNull { it.id == id.value }?.toDomain(library)
        }

    override suspend fun create(name: String): PlaylistId {
        val id = nextId.getAndIncrement()
        edit { current ->
            current + StoredPlaylist(id = id, name = uniqueName(name, current), entries = emptyList())
        }
        return PlaylistId(id)
    }

    override suspend fun rename(id: PlaylistId, name: String) {
        edit { current ->
            current.map { playlist ->
                if (playlist.id != id.value) {
                    playlist
                } else {
                    playlist.copy(name = uniqueName(name, current - playlist))
                }
            }
        }
    }

    override suspend fun delete(id: PlaylistId) {
        edit { current -> current.filterNot { it.id == id.value } }
    }

    override suspend fun addTracks(id: PlaylistId, tracks: List<Track>) {
        // 同じ曲の重複は許す（同じ曲を2回入れたい場面がある）。
        editOne(id) { playlist ->
            playlist.copy(
                entries = playlist.entries + tracks.map {
                    StoredEntry(trackId = it.id.value, titleSnapshot = it.title)
                },
            )
        }
    }

    override suspend fun removeEntry(id: PlaylistId, position: Int) {
        editOne(id) { playlist ->
            playlist.copy(entries = playlist.entries.filterIndexed { index, _ -> index != position })
        }
    }

    override suspend fun move(id: PlaylistId, from: Int, to: Int) {
        editOne(id) { playlist ->
            playlist.copy(entries = moveItem(playlist.entries, from, to))
        }
    }

    /**
     * 状態を差し替えて**その場で書く。**
     *
     * まとめ書きにしない。プレイリストは高々数百行で、書くのが重くない。
     * **落ちた時に「さっき作ったものが無い」となるほうが害が大きい。**
     */
    private fun edit(transform: (List<StoredPlaylist>) -> List<StoredPlaylist>) {
        val next = stored.value.copy(playlists = transform(stored.value.playlists))
        stored.value = next
        store.write(next)
    }

    private fun editOne(id: PlaylistId, transform: (StoredPlaylist) -> StoredPlaylist) {
        edit { current ->
            current.map { if (it.id == id.value) transform(it) else it }
        }
    }

    /**
     * 同名があれば `(2)` を付ける。**上書きしない**（`PlaylistRepository` の契約）。
     * 取り返しがつかず、ユーザーが期待する挙動でもない。
     */
    private fun uniqueName(desired: String, others: List<StoredPlaylist>): String {
        val taken = others.map { it.name }.toSet()
        if (desired !in taken) return desired
        return generateSequence(2) { it + 1 }
            .map { "$desired ($it)" }
            .first { it !in taken }
    }

    /**
     * 保存形から domain へ。**位置はここで振り直す**（0..n-1 の隙間なし。docs/08 §1.2）。
     * 保存形に position を持たせていないのは、並びそのものが順序だから。
     */
    private fun StoredPlaylist.toDomain(library: Map<TrackId, Track>): Playlist = Playlist(
        id = PlaylistId(id),
        name = name,
        entries = entries.mapIndexed { index, entry ->
            PlaylistEntry(
                position = index,
                trackId = TrackId(entry.trackId),
                titleSnapshot = entry.titleSnapshot,
                track = library[TrackId(entry.trackId)],
            )
        },
    )
}
