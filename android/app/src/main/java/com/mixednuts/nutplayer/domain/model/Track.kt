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
    /** 第1階層フォルダ名。一覧の副題に使う表示用の値（docs/adr/0018）。 */
    val series: SeriesName,
    /**
     * 音源ルートからの相対パス。`ラブライブ/μ's/アルバム/曲.flac` の形。
     *
     * フォルダツリーの組み立てと M3U の書き出しに使う。
     * **サーバが未対応の版では null** になるので、両方の経路が null で成立させる
     * （docs/08-playlist-and-m3u.md §7.4）。
     */
    val relativePath: String?,
    val discNumber: Int?,
    val trackNumber: Int?,
    val durationSeconds: Double,
    val quality: AudioQuality,
    val hasArtwork: Boolean,
)
