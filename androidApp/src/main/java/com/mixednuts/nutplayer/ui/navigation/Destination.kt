package com.mixednuts.nutplayer.ui.navigation

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.PlaylistId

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

    /**
     * 再生画面。
     *
     * [showingQueue] は**開いた直後にキューを出すか**（docs/adr/0067 決定4）。
     * 上の階層からまとめて再生した人は「何が載ったか」を知らないので、出した状態で開く。
     *
     * **符号化は要らない。** 真偽値で、[RouteArgumentCodec] が守る「生値を埋めると
     * 壊れる文字」（`μ's` の `'` や区切りの `/`）を取りえない。
     */
    data class Player(val showingQueue: Boolean = false) : Destination {
        override val route: String = "player?$ARG_SHOWING_QUEUE=$showingQueue"

        companion object {
            const val ARG_SHOWING_QUEUE: String = "showingQueue"
            const val PATTERN: String = "player?$ARG_SHOWING_QUEUE={$ARG_SHOWING_QUEUE}"
        }
    }

    data object Settings : Destination {
        override val route: String = "settings"
    }

    data object AudioEffect : Destination {
        override val route: String = "audio-effect"
    }

    data object UserGuide : Destination {
        override val route: String = "user-guide"
    }

    /**
     * ライブラリの出所を選ぶ（docs/adr/0076 決定7）。
     *
     * **起動時の入口になりうる。** まだ選んでいなければここへ送る。
     */
    data object SourceChooser : Destination {
        override val route: String = "source-chooser"
    }

    /** ライセンス（docs/adr/0074 決定8）。設定から開く。 */
    data object License : Destination {
        override val route: String = "license"
    }
}
