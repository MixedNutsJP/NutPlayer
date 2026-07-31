package com.mixednuts.nutplayer.domain.model

/**
 * 1曲。ライブラリの単一の真実であり、アルバムとアーティストはこれの集約から導出される
 * （docs/05-data-model.md §1）。
 */
data class Track(
    val id: TrackId,
    val title: String,
    /** 楽曲ごとの実演者。声優連名などを含むため一覧の集約には使わない。 */
    val artist: String,
    val albumId: AlbumId,
    val albumTitle: String,
    /** 集約キー。 */
    val albumArtist: ArtistName,
    /** 第1階層フォルダ名。ラブライブ等のフランチャイズ軸。 */
    val series: SeriesName,
    val discNumber: Int?,
    val trackNumber: Int?,
    val durationSeconds: Double,
    val quality: AudioQuality,
    val hasArtwork: Boolean,
)
