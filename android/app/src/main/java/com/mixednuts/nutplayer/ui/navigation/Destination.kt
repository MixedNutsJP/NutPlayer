package com.mixednuts.nutplayer.ui.navigation

import com.mixednuts.nutplayer.domain.model.AlbumId

/**
 * 画面。文字列を直接扱わず sealed で持つ（docs/06-coding-standards.md §1.5）。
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

    data class AlbumDetail(val albumId: AlbumId) : Destination {
        override val route: String = "album/${albumId.value}"

        companion object {
            const val PATTERN: String = "album/{albumId}"
            const val ARG_ALBUM_ID: String = "albumId"
        }
    }

    data object Player : Destination {
        override val route: String = "player"
    }

    data object Settings : Destination {
        override val route: String = "settings"
    }
}
