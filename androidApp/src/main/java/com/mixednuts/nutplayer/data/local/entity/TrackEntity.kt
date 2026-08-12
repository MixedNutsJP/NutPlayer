package com.mixednuts.nutplayer.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room に永続化する唯一のエンティティ。
 *
 * アルバムとアーティストは DAO の集約クエリで射影として導出する。同期対象を1種類に
 * 絞ることで「トラックだけ新しくアルバムが古い」という不整合を原理的に排除する
 * （docs/05-data-model.md §1）。
 */
@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["album_id"]),
        Index(value = ["album_artist"]),
        Index(value = ["series"]),
        // フォルダツリーの組み立てと M3U の照合で引く（docs/adr/0018）。
        Index(value = ["rel_path"]),
    ],
)
data class TrackEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "artist") val artist: String,
    @ColumnInfo(name = "album_id") val albumId: String,
    @ColumnInfo(name = "album") val album: String,
    @ColumnInfo(name = "album_artist") val albumArtist: String,
    @ColumnInfo(name = "series") val series: String,
    @ColumnInfo(name = "disc_no") val discNumber: Int?,
    @ColumnInfo(name = "track_no") val trackNumber: Int?,
    @ColumnInfo(name = "year") val year: Int?,
    @ColumnInfo(name = "duration") val durationSeconds: Double,
    @ColumnInfo(name = "codec") val codec: String,
    @ColumnInfo(name = "sample_rate") val sampleRateHz: Int,
    @ColumnInfo(name = "bit_depth") val bitDepth: Int?,
    @ColumnInfo(name = "channels") val channels: Int,
    @ColumnInfo(name = "bitrate") val bitrateKbps: Int?,
    @ColumnInfo(name = "has_art") val hasArtwork: Boolean,
    /** 音源ルートからの相対パス。サーバが未対応の版では null。 */
    @ColumnInfo(name = "rel_path") val relativePath: String?,
    // 検索用。サーバと同一規則で正規化した値（docs/05-data-model.md §6）。
    @ColumnInfo(name = "title_norm") val titleNormalized: String,
    @ColumnInfo(name = "album_norm") val albumNormalized: String,
    @ColumnInfo(name = "artist_norm") val artistNormalized: String,
)
