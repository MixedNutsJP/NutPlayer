package com.mixednuts.nutplayer.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.ui.component.MiniPlayer
import com.mixednuts.nutplayer.ui.screen.album.AlbumDetailScreen
import com.mixednuts.nutplayer.ui.screen.effect.AudioEffectScreen
import com.mixednuts.nutplayer.ui.screen.artist.ArtistDetailScreen
import com.mixednuts.nutplayer.ui.screen.library.LibraryScreen
import com.mixednuts.nutplayer.ui.screen.login.LoginScreen
import com.mixednuts.nutplayer.ui.screen.player.PlaybackViewModel
import com.mixednuts.nutplayer.ui.screen.player.PlayerScreen
import com.mixednuts.nutplayer.ui.screen.root.RootUiState
import com.mixednuts.nutplayer.ui.screen.root.RootViewModel
import com.mixednuts.nutplayer.ui.screen.series.SeriesDetailScreen
import com.mixednuts.nutplayer.ui.screen.serversetup.ServerSetupScreen
import com.mixednuts.nutplayer.ui.screen.playlist.PlaylistDetailScreen
import com.mixednuts.nutplayer.ui.screen.playlist.rememberM3uPickers
import com.mixednuts.nutplayer.ui.screen.playlist.TransferResultDialog
import com.mixednuts.nutplayer.ui.screen.playlist.PlaylistTransferViewModel
import com.mixednuts.nutplayer.domain.model.Playlist
import com.mixednuts.nutplayer.ui.screen.settings.SettingsScreen

@Composable
fun NutPlayerNavHost(
    navController: NavHostController,
    rootViewModel: RootViewModel = hiltViewModel(),
) {
    val root by rootViewModel.state.collectAsStateWithLifecycle()
    val session by rootViewModel.session.collectAsStateWithLifecycle()

    // Activity スコープで持つことで、ミニプレーヤーと再生画面が同じ状態を見る。
    val playbackViewModel: PlaybackViewModel = hiltViewModel()
    val playbackState by playbackViewModel.state.collectAsStateWithLifecycle()

    val start = (root as? RootUiState.Routed)?.start ?: Destination.Splash

    // リフレッシュ失敗などでセッションを失ったらログイン画面へ戻す。
    // 判定は Root に集約してあり、各画面では行わない。
    LaunchedEffect(session) {
        val current = navController.currentDestination?.route
        val onAuthScreen = current == Destination.Login.route ||
            current == Destination.ServerSetup.route ||
            current == Destination.Splash.route
        if (session is Session.Unauthenticated && !onAuthScreen && root is RootUiState.Routed) {
            navController.navigate(Destination.Login.route) {
                popUpTo(0) { inclusive = true }
            }
        }
    }

    val miniPlayer: @Composable () -> Unit = {
        MiniPlayer(
            state = playbackState,
            artworkUrl = playbackState.currentTrack?.let(playbackViewModel::coverUrlOf),
            onToggle = playbackViewModel::toggle,
            onSkipNext = playbackViewModel::skipToNext,
            onExpand = { navController.navigate(Destination.Player.route) },
        )
    }

    NavHost(navController = navController, startDestination = start.route) {
        composable(Destination.Splash.route) {
            com.mixednuts.nutplayer.ui.component.LoadingIndicator()
        }

        composable(Destination.ServerSetup.route) {
            ServerSetupScreen(
                onConfigured = {
                    navController.navigate(Destination.Login.route) {
                        popUpTo(Destination.ServerSetup.route) { inclusive = true }
                    }
                },
            )
        }

        composable(Destination.Login.route) {
            LoginScreen(
                onLoggedIn = {
                    navController.navigate(Destination.Library.route) {
                        popUpTo(0) { inclusive = true }
                    }
                },
                onChangeServer = { navController.navigate(Destination.ServerSetup.route) },
            )
        }

        composable(Destination.Library.route) {
            val transfer: PlaylistTransferViewModel = hiltViewModel()
            val transferState by transfer.state.collectAsStateWithLifecycle()
            val pickers = rememberM3uPickers(
                onOpen = transfer::onFileChosenForImport,
                onCreate = {},
            )

            TransferResultDialog(transferState, transfer::onResultHandled)

            LibraryScreen(
                onSeriesClick = { navController.navigate(Destination.SeriesDetail(it).route) },
                onArtistClick = { navController.navigate(Destination.ArtistDetail(it).route) },
                onAlbumClick = { navController.navigate(Destination.AlbumDetail(it).route) },
                onPlaylistClick = { navController.navigate(Destination.PlaylistDetail(it).route) },
                onImportPlaylistClick = pickers.openFile,
                onSettingsClick = { navController.navigate(Destination.Settings.route) },
                coverUrlOf = playbackViewModel::coverUrlOf,
                bottomBar = miniPlayer,
            )
        }

        composable(
            route = Destination.SeriesDetail.PATTERN,
            arguments = listOf(
                navArgument(Destination.SeriesDetail.ARG_SERIES) { type = NavType.StringType },
            ),
        ) {
            SeriesDetailScreen(
                onBack = navController::popBackStack,
                onArtistClick = { navController.navigate(Destination.ArtistDetail(it).route) },
                onAlbumClick = { navController.navigate(Destination.AlbumDetail(it).route) },
                coverUrlOf = playbackViewModel::coverUrlOf,
                bottomBar = miniPlayer,
            )
        }

        composable(
            route = Destination.PlaylistDetail.PATTERN,
            arguments = listOf(
                navArgument(Destination.PlaylistDetail.ARG_PLAYLIST_ID) {
                    type = NavType.StringType
                },
            ),
        ) {
            val transfer: PlaylistTransferViewModel = hiltViewModel()
            val transferState by transfer.state.collectAsStateWithLifecycle()

            // 「どのプレイリストを書き出すか」は保存先を選ぶ間だけ覚えておく。
            var exporting by remember { mutableStateOf<Playlist?>(null) }
            val pickers = rememberM3uPickers(
                onOpen = {},
                onCreate = { target ->
                    exporting?.let { transfer.onFileChosenForExport(it.id, it.name, target) }
                    exporting = null
                },
            )

            TransferResultDialog(transferState, transfer::onResultHandled)

            PlaylistDetailScreen(
                onBack = navController::popBackStack,
                onExportClick = { playlist ->
                    exporting = playlist
                    // 既定のファイル名は非同期に決まる。返ってから保存画面を出す。
                    transfer.suggestFileName(playlist.id, pickers.createFile)
                },
                bottomBar = miniPlayer,
            )
        }

        composable(
            route = Destination.ArtistDetail.PATTERN,
            arguments = listOf(
                navArgument(Destination.ArtistDetail.ARG_ARTIST_NAME) { type = NavType.StringType },
            ),
        ) {
            ArtistDetailScreen(
                onBack = navController::popBackStack,
                onAlbumClick = { navController.navigate(Destination.AlbumDetail(it).route) },
                coverUrlOf = playbackViewModel::coverUrlOf,
                bottomBar = miniPlayer,
            )
        }

        composable(
            route = Destination.AlbumDetail.PATTERN,
            arguments = listOf(
                navArgument(Destination.AlbumDetail.ARG_ALBUM_ID) { type = NavType.StringType },
            ),
        ) {
            AlbumDetailScreen(
                onBack = navController::popBackStack,
                coverUrlOf = playbackViewModel::coverUrlOf,
                bottomBar = miniPlayer,
            )
        }

        composable(Destination.Player.route) {
            PlayerScreen(
                onCollapse = navController::popBackStack,
                onAudioEffectClick = {
                    navController.navigate(Destination.AudioEffect.route)
                },
                viewModel = playbackViewModel,
            )
        }

        composable(Destination.AudioEffect.route) {
            AudioEffectScreen(onBack = navController::popBackStack)
        }

        composable(Destination.Settings.route) {
            SettingsScreen(
                onBack = navController::popBackStack,
                onAudioEffectClick = {
                    navController.navigate(Destination.AudioEffect.route)
                },
                onLoggedOut = {
                    navController.navigate(Destination.Login.route) {
                        popUpTo(0) { inclusive = true }
                    }
                },
            )
        }
    }
}
