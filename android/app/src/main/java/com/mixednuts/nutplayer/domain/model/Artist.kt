package com.mixednuts.nutplayer.domain.model

/**
 * ALBUMARTIST で集約したアーティスト。
 *
 * ARTIST で集約すると「星井美希 (長谷川明子), 高槻やよい (仁後真耶子), …」のような
 * 連名が1アーティストとして並ぶため使わない（docs/adr/0003）。
 */
data class Artist(
    val name: ArtistName,
    /** 所属シリーズ。同一アーティストが複数シリーズに跨る場合は代表値。 */
    val series: SeriesName,
    val albumCount: Int,
    val trackCount: Int,
)
