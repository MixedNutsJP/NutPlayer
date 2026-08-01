package com.mixednuts.nutplayer.ui.navigation

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.SeriesName

/**
 * 画面。文字列を直接扱わず sealed で持つ（docs/06-coding-standards.md §1.5）。
 *
 * route に載せる可変引数は **必ず [RouteArgumentCodec] を通す**（docs/adr/0010）。
 * 生値を埋めると `μ's` や `V.A. / Various` で画面が開かない。
 */
sealed interface Destination {

    val route: String

    data object Splash : Destination {
        override val route: String = "splash"
    }

    data object ServerSetup : Destination {
        override val route: String = "server-setup"
    }

    data object Login : Destination {
        override val route: String = "login"
    }

    data object Library : Destination {
        override val route: String = "library"
    }

    data class SeriesDetail(val series: SeriesName) : Destination {
        override val route: String = "series/${RouteArgumentCodec.encode(series.value)}"

        companion object {
            const val PATTERN: String = "series/{series}"
            const val ARG_SERIES: String = "series"
        }
    }

    data class ArtistDetail(val artistName: ArtistName) : Destination {
        override val route: String = "artist/${RouteArgumentCodec.encode(artistName.value)}"

        companion object {
            const val PATTERN: String = "artist/{artistName}"
            const val ARG_ARTIST_NAME: String = "artistName"
        }
    }

    data class AlbumDetail(val albumId: AlbumId) : Destination {
        override val route: String = "album/${RouteArgumentCodec.encode(albumId.value)}"

        companion object {
            const val PATTERN: String = "album/{albumId}"
            const val ARG_ALBUM_ID: String = "albumId"
        }
    }

    /**
     * 数値なので生で埋めても壊れないが、**例外を作らず符号化する**。
     * 「この引数は生で埋めてよいか」を毎回判断する状態にしないため（docs/adr/0010）。
     */
    data class PlaylistDetail(val playlistId: PlaylistId) : Destination {
        override val route: String =
            "playlist/${RouteArgumentCodec.encode(playlistId.value.toString())}"

        companion object {
            const val PATTERN: String = "playlist/{playlistId}"
            const val ARG_PLAYLIST_ID: String = "playlistId"
        }
    }

    data object Player : Destination {
        override val route: String = "player"
    }

    data object Settings : Destination {
        override val route: String = "settings"
    }

    data object AudioEffect : Destination {
        override val route: String = "audio-effect"
    }
}
