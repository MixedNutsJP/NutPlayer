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
     * アルバムはトラックの集約から導出する。[albumArtist] が null なら絞り込まない。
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
        GROUP BY album_id
        ORDER BY album_artist COLLATE NOCASE, album COLLATE NOCASE
        """,
    )
    fun observeAlbums(albumArtist: String?): Flow<List<AlbumProjection>>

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

    @Upsert
    suspend fun upsertAll(tracks: List<TrackEntity>)

    @Query("DELETE FROM tracks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM tracks")
    suspend fun deleteAll()
}
