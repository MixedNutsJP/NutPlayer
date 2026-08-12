package com.mixednuts.nutplayer.data.local.user.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.mixednuts.nutplayer.data.local.user.dao.PlaylistSummaryProjection
import com.mixednuts.nutplayer.data.local.user.entity.PlaylistEntity
import com.mixednuts.nutplayer.data.local.user.entity.PlaylistEntryEntity
import com.mixednuts.nutplayer.domain.playlist.moveItem
import kotlinx.coroutines.flow.Flow

/**
 * プレイリストの読み書き。
 *
 * **並べ替えと削除は `@Transaction` にまとめる。**
 * 分けると途中状態が Flow に流れ、UI が一瞬乱れる（docs/08-playlist-and-m3u.md §1.2）。
 */
@Dao
interface PlaylistDao {

    /** 一覧用。曲の実体は引かず、件数だけ数える。 */
    @Query("""
        SELECT p.id AS id, p.name AS name,
               (SELECT COUNT(*) FROM playlist_entries e WHERE e.playlist_id = p.id) AS trackCount
        FROM playlists p
        ORDER BY p.updated_at DESC
    """)
    fun observeSummaries(): Flow<List<PlaylistSummaryProjection>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    fun observePlaylist(id: Long): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlist_entries WHERE playlist_id = :id ORDER BY position")
    fun observeEntries(id: Long): Flow<List<PlaylistEntryEntity>>

    @Query("SELECT * FROM playlist_entries WHERE playlist_id = :id ORDER BY position")
    suspend fun entriesOf(id: Long): List<PlaylistEntryEntity>

    @Query("SELECT name FROM playlists")
    suspend fun allNames(): List<String>

    @Insert
    suspend fun insert(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateName(id: Long, name: String, updatedAt: Long)

    @Query("UPDATE playlists SET updated_at = :updatedAt WHERE id = :id")
    suspend fun touch(id: Long, updatedAt: Long)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun delete(id: Long)

    @Insert
    suspend fun insertEntries(entries: List<PlaylistEntryEntity>)

    @Query("DELETE FROM playlist_entries WHERE playlist_id = :id")
    suspend fun deleteEntries(id: Long)

    /** 末尾に足す。既存の位置は動かさない。 */
    @Transaction
    suspend fun appendEntries(
        playlistId: Long,
        newEntries: List<PlaylistEntryEntity>,
        updatedAt: Long,
    ) {
        val offset = entriesOf(playlistId).size
        insertEntries(
            newEntries.mapIndexed { index, entry ->
                entry.copy(playlistId = playlistId, position = offset + index)
            },
        )
        touch(playlistId, updatedAt)
    }

    /**
     * 1行削除して番号を詰める。
     *
     * **全削除してから入れ直す**。位置を1つずつ `UPDATE` でずらすと、
     * 主キー `(playlist_id, position)` の衝突が途中で起きる。
     * 高々数百行なので書き直しのコストは問題にならない。
     */
    @Transaction
    suspend fun removeEntry(playlistId: Long, position: Int, updatedAt: Long) {
        val remaining = entriesOf(playlistId).filter { it.position != position }
        deleteEntries(playlistId)
        insertEntries(remaining.mapIndexed { index, entry -> entry.copy(position = index) })
        touch(playlistId, updatedAt)
    }

    /** 並べ替え。添字の規則は [moveItem] に一本化してある。 */
    @Transaction
    suspend fun move(playlistId: Long, from: Int, to: Int, updatedAt: Long) {
        val reordered = moveItem(entriesOf(playlistId), from, to)
        deleteEntries(playlistId)
        insertEntries(reordered.mapIndexed { index, entry -> entry.copy(position = index) })
        touch(playlistId, updatedAt)
    }
}
