package com.mixednuts.nutplayer.domain.repository

import com.mixednuts.nutplayer.domain.model.Playlist
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.PlaylistSummary
import com.mixednuts.nutplayer.domain.model.Track
import kotlinx.coroutines.flow.Flow

/**
 * プレイリストの保持。**サーバとは同期しない**（docs/adr/0015）。
 *
 * [LibraryRepository] と分けているのは、支えている DB が違うため
 * （docs/adr/0016）。将来サーバ同期を足すときはこの実装だけを差し替える。
 */
interface PlaylistRepository {

    /** 一覧。曲の実体は解決しない（名前と件数だけ要る）。 */
    fun observePlaylists(): Flow<List<PlaylistSummary>>

    /** 削除済みなら null。画面が `NotFound` を出せるようにする。 */
    fun observePlaylist(id: PlaylistId): Flow<Playlist?>

    /**
     * 作成して ID を返す。
     *
     * **同名があれば `(2)` を付ける。上書きしない。**
     * 取り返しがつかず、ユーザーが期待する挙動でもないため。
     */
    suspend fun create(name: String): PlaylistId

    suspend fun rename(id: PlaylistId, name: String)

    suspend fun delete(id: PlaylistId)

    /** 末尾に足す。同じ曲の重複は許す（同じ曲を2回入れたい場面がある）。 */
    suspend fun addTracks(id: PlaylistId, tracks: List<Track>)

    suspend fun removeEntry(id: PlaylistId, position: Int)

    suspend fun move(id: PlaylistId, from: Int, to: Int)
}
