package com.mixednuts.nutplayer.domain.model

/** トラックの集約から導出されるアルバム。単体で永続化はしない。 */
data class Album(
    val id: AlbumId,
    val title: String,
    val albumArtist: ArtistName,
    val series: SeriesName,
    val year: Int?,
    val trackCount: Int,
    val discCount: Int,
    val hasArtwork: Boolean,
    /** 収録曲に1曲でもハイレゾがあれば true。HR バッジの表示に使う。 */
    val isHighResolution: Boolean,
)
