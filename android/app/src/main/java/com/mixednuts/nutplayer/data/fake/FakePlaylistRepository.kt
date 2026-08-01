package com.mixednuts.nutplayer.data.fake

import com.mixednuts.nutplayer.domain.model.Playlist
import com.mixednuts.nutplayer.domain.model.PlaylistEntry
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.PlaylistSummary
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.playlist.moveItem
import com.mixednuts.nutplayer.domain.repository.PlaylistRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Singleton

/**
 * 端末もサーバも要らないユースケース試験用（docs/adr/0007 と同じ狙い）。
 *
 * **Room の SQL は検証できない**が、「同名なら (2) が付く」「削除で行も消える」
 * といった規則はここで固定できる。DAO の実挙動は実機確認に回す。
 *
 * `src/main` に置くのは既存の [FakeLibraryRepository] に合わせたため。
 * したがって docs/06 §6 の規約検査の対象になる。
 */
@Singleton
class FakePlaylistRepository @Inject constructor() : PlaylistRepository {

    private val state = MutableStateFlow<List<Playlist>>(emptyList())
    private val nextId = AtomicLong(1)

    override fun observePlaylists(): Flow<List<PlaylistSummary>> =
        state.map { playlists ->
            playlists.map { PlaylistSummary(it.id, it.name, it.trackCount) }
        }

    override fun observePlaylist(id: PlaylistId): Flow<Playlist?> =
        state.map { playlists -> playlists.firstOrNull { it.id == id } }

    override suspend fun create(name: String): PlaylistId {
        val id = PlaylistId(nextId.getAndIncrement())
        state.update { current ->
            current + Playlist(id = id, name = uniqueName(name, current), entries = emptyList())
        }
        return id
    }

    override suspend fun rename(id: PlaylistId, name: String) {
        state.update { current ->
            current.map { playlist ->
                if (playlist.id == id) {
                    playlist.copy(name = uniqueName(name, current - playlist))
                } else {
                    playlist
                }
            }
        }
    }

    override suspend fun delete(id: PlaylistId) {
        state.update { current -> current.filterNot { it.id == id } }
    }

    override suspend fun addTracks(id: PlaylistId, tracks: List<Track>) {
        edit(id) { playlist ->
            val offset = playlist.entries.size
            playlist.copy(
                entries = playlist.entries + tracks.mapIndexed { index, track ->
                    PlaylistEntry(
                        position = offset + index,
                        trackId = track.id,
                        titleSnapshot = track.title,
                        track = track,
                    )
                },
            )
        }
    }

    override suspend fun removeEntry(id: PlaylistId, position: Int) {
        edit(id) { playlist ->
            playlist.copy(entries = renumber(playlist.entries.filterNot { it.position == position }))
        }
    }

    override suspend fun move(id: PlaylistId, from: Int, to: Int) {
        edit(id) { playlist ->
            playlist.copy(entries = renumber(moveItem(playlist.entries, from, to)))
        }
    }

    /** 位置は常に 0..n-1 の隙間なしに保つ（docs/08 §1.2）。 */
    private fun renumber(entries: List<PlaylistEntry>): List<PlaylistEntry> =
        entries.mapIndexed { index, entry -> entry.copy(position = index) }

    private fun edit(id: PlaylistId, transform: (Playlist) -> Playlist) {
        state.update { current ->
            current.map { if (it.id == id) transform(it) else it }
        }
    }

    private fun uniqueName(desired: String, others: List<Playlist>): String {
        val taken = others.map { it.name }.toSet()
        if (desired !in taken) return desired
        return generateSequence(2) { it + 1 }
            .map { "$desired ($it)" }
            .first { it !in taken }
    }
}
