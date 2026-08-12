package com.mixednuts.nutplayer.data.local.dao

/**
 * 集約クエリの戻り値。Room の射影を Any や Map で受けないための専用型
 * （docs/06-coding-standards.md §1.1）。
 */
data class AlbumProjection(
    val albumId: String,
    val album: String,
    val albumArtist: String,
    val series: String,
    val year: Int?,
    val trackCount: Int,
    val discCount: Int,
    /** SQLite の MAX(has_art) は INTEGER を返すが、Room が Boolean に写す。 */
    val hasArtwork: Boolean,
    val maxSampleRate: Int,
    /** 収録曲すべてが MP3 の場合 null。 */
    val maxBitDepth: Int?,
)

data class ArtistProjection(
    val albumArtist: String,
    val series: String,
    val albumCount: Int,
    val trackCount: Int,
)

