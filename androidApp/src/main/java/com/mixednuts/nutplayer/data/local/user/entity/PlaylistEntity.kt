package com.mixednuts.nutplayer.data.local.user.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * プレイリスト本体。**キャッシュ DB とは別の `nutplayer_user.db` に置く**
 * （docs/adr/0016）。サーバに複製が無く、失うと復元できないため。
 */
@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "created_at") val createdAtEpochMs: Long,
    @ColumnInfo(name = "updated_at") val updatedAtEpochMs: Long,
)

/**
 * プレイリストの1行。
 *
 * **[position] を主キーに含めるのが要点。** 同じ位置に2行入る状態を DB が拒むので、
 * 並べ替えの実装を間違えたときに不整合がその場で例外になる
 * （docs/08-playlist-and-m3u.md §1.2）。
 */
@Entity(
    tableName = "playlist_entries",
    primaryKeys = ["playlist_id", "position"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlist_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("playlist_id"), Index("track_id")],
)
data class PlaylistEntryEntity(
    @ColumnInfo(name = "playlist_id") val playlistId: Long,
    /** 0..n-1 の隙間なし。並べ替えは1トランザクションで全行を書き直す。 */
    @ColumnInfo(name = "position") val position: Int,
    /**
     * キャッシュ DB の `tracks.id`。
     *
     * **DB をまたぐので外部キーを張れない。** これは制約ではなく性質で、
     * だからこそキャッシュを捨ててもプレイリストが生き残る（docs/adr/0016）。
     */
    @ColumnInfo(name = "track_id") val trackId: Long,
    /**
     * 追加した時点の曲名。
     *
     * 意図的な非正規化。キャッシュ DB を捨てた直後やサーバから曲が消えた場合に
     * `track_id` が解決できなくなるが、**行を消さずにこれで描く**。
     * 曲が減ったことがユーザーに見える方がよい。
     */
    @ColumnInfo(name = "title_snapshot") val titleSnapshot: String,
)
