package com.mixednuts.nutplayer.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.mixednuts.nutplayer.data.local.entity.TrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {

    @Query("SELECT * FROM tracks WHERE id = :id")
    suspend fun findById(id: Long): TrackEntity?

    @Query(
        """
        SELECT * FROM tracks
        WHERE album_id = :albumId
        ORDER BY COALESCE(disc_no, 1), COALESCE(track_no, 0), title
        """,
    )
    fun observeByAlbum(albumId: String): Flow<List<TrackEntity>>

    /**
     * アルバムはトラックの集約から導出する。null の引数は絞り込みに使わない。
     *
     * 呼び出し側（LibraryRepositoryImpl）は AlbumFilter で受け取り、ここへ翻訳する。
     * 「両方指定」は意味を持たないが、SQL 側で表現できないため domain 型で防ぐ。
     */
    @Query(
        """
        SELECT album_id      AS albumId,
               album         AS album,
               album_artist  AS albumArtist,
               series        AS series,
               MAX(year)     AS year,
               COUNT(*)      AS trackCount,
               COUNT(DISTINCT COALESCE(disc_no, 1)) AS discCount,
               MAX(has_art)  AS hasArtwork,
               MAX(sample_rate) AS maxSampleRate,
               MAX(bit_depth)   AS maxBitDepth
        FROM tracks
        WHERE (:albumArtist IS NULL OR album_artist = :albumArtist)
          AND (:series      IS NULL OR series       = :series)
        GROUP BY album_id
        ORDER BY album_artist COLLATE NOCASE, album COLLATE NOCASE
        """,
    )
    fun observeAlbums(albumArtist: String?, series: String?): Flow<List<AlbumProjection>>

    @Query(
        """
        SELECT album_artist AS albumArtist,
               MIN(series)  AS series,
               COUNT(DISTINCT album_id) AS albumCount,
               COUNT(*)     AS trackCount
        FROM tracks
        GROUP BY album_artist
        ORDER BY album_artist COLLATE NOCASE
        """,
    )
    fun observeArtists(): Flow<List<ArtistProjection>>

    /**
     * シリーズ（第1階層フォルダ）の集約。tracks.series にはインデックスがあるため
     * スキーマ変更もマイグレーションも不要（docs/adr/0011）。
     */
    @Query(
        """
        SELECT series                       AS series,
               MIN(album_artist)            AS representativeArtist,
               COUNT(DISTINCT album_artist) AS artistCount,
               COUNT(DISTINCT album_id)     AS albumCount,
               COUNT(*)                     AS trackCount
        FROM tracks
        GROUP BY series
        ORDER BY series COLLATE NOCASE
        """,
    )
    fun observeSeries(): Flow<List<SeriesProjection>>

    @Upsert
    suspend fun upsertAll(tracks: List<TrackEntity>)

    @Query("DELETE FROM tracks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM tracks")
    suspend fun deleteAll()

    /**
     * プレイリストの曲を解決する。**DB をまたぐので JOIN が書けない**（docs/adr/0016）。
     * 突き合わせは Repository が Kotlin 側で行う。
     */
    @Query("SELECT * FROM tracks WHERE id IN (:ids)")
    suspend fun findByIds(ids: List<Long>): List<TrackEntity>

    /** 全曲。M3U の照合とフォルダツリーの材料（docs/08）。 */
    @Query("SELECT * FROM tracks ORDER BY rel_path COLLATE NOCASE, title COLLATE NOCASE")
    fun observeAll(): Flow<List<TrackEntity>>
}
