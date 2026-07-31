package com.mixednuts.nutplayer.domain.model

/**
 * アルバム一覧の絞り込み条件。
 *
 * `observeAlbums(albumArtist: ArtistName?, series: SeriesName?)` のように
 * nullable を並べると「両方指定」という意味のない組み合わせが型として作れてしまう
 * （docs/06-coding-standards.md §1.5）。
 *
 * DAO 側は `(:p IS NULL OR col = :p)` のままで、Repository 実装が when で翻訳する。
 * SQL の都合を domain へ漏らさないため。
 */
sealed interface AlbumFilter {

    data object All : AlbumFilter

    data class ByArtist(val artist: ArtistName) : AlbumFilter

    data class BySeries(val series: SeriesName) : AlbumFilter
}
