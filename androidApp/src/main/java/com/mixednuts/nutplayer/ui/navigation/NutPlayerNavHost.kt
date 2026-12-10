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
import com.mixednuts.nutplayer.ui.screen.about.LicenseScreen
import com.mixednuts.nutplayer.ui.screen.source.SourceChooserScreen
import com.mixednuts.nutplayer.ui.screen.guide.UserGuideScreen
import com.mixednuts.nutplayer.ui.screen.artist.ArtistDetailScreen
import com.mixednuts.nutplayer.ui.screen.library.LibraryScreen
import com.mixednuts.nutplayer.ui.screen.login.LoginScreen
import com.mixednuts.nutplayer.ui.screen.player.PlaybackViewModel
import com.mixednuts.nutplayer.ui.screen.player.PlayerScreen
import com.mixednuts.nutplayer.ui.screen.root.HandoffDialog
import com.mixednuts.nutplayer.ui.screen.root.HandoffStatus
import com.mixednuts.nutplayer.ui.screen.root.RootUiState
import com.mixednuts.nutplayer.ui.screen.root.RootViewModel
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

    // 前に選んだフォルダ（docs/adr/0076 決定7）。選び直さずに済ませられるように出す。
    val savedOfflineRoot by rootViewModel.savedOfflineRoot.collectAsStateWithLifecycle()

    // リフレッシュ失敗などでセッションを失ったらログイン画面へ戻す。
    // 判定は Root に集約してあり、各画面では行わない。
    LaunchedEffect(session) {
        val current = navController.currentDestination?.route
        val onAuthScreen = current == Destination.Login.route ||
            current == Destination.ServerSetup.route ||
            current == Destination.Splash.route ||
            // 使い方はログイン前から読める（docs/adr/0027）。
            // ここに入れないと、読んでいる最中にセッションが切れて画面が消える。
            current == Destination.UserGuide.route ||
            // ライセンスも同じ（docs/adr/0074 決定8）。**認証と関係のない表示。**
            current == Destination.License.route ||
            // 出所の選択も認証の前（docs/adr/0076 決定7）。
            // **オフラインを選ぼうとしている人をログイン画面へ送らない。**
            current == Destination.SourceChooser.route
        if (session is Session.Unauthenticated && !onAuthScreen && root is RootUiState.Routed) {
            navController.navigate(Destination.Login.route) {
                popUpTo(0) { inclusive = true }
            }
        }
    }

    // 招待リンクからの引き継ぎ（docs/adr/0021）。
    // リンクはどの画面を開いていても届くので、NavHost の外に置く。
    val handoff by rootViewModel.handoff.collectAsStateWithLifecycle()

    LaunchedEffect(handoff) {
        if (handoff is HandoffStatus.Succeeded) {
            navController.navigate(Destination.Library.route) {
                popUpTo(0) { inclusive = true }
            }
            rootViewModel.onHandoffHandled()
        }
    }
    HandoffDialog(
        status = handoff,
        onDismiss = rootViewModel::onHandoffHandled,
        onConfirmServer = rootViewModel::onServerConfirmed,
        onRejectServer = rootViewModel::onServerRejected,
    )

    /**
     * 設定への導線（docs/adr/0026）。ミニプレイヤーと同じく**ここで1つ組み立てて配る**。
     * 画面側は NavController を知らないままにする。
     *
     * `launchSingleTop` を付けるのは、歯車を素早く2回押したときに設定が2枚積まれるのを
     * 防ぐため。入口が5画面に増えるぶん、踏む機会も増える。
     */
    val openSettings: () -> Unit = {
        navController.navigate(Destination.Settings.route) { launchSingleTop = true }
    }

    /** 使い方。設定・ログイン・サーバ設定の3箇所から開く（docs/adr/0027）。 */
    val openUserGuide: () -> Unit = {
        navController.navigate(Destination.UserGuide.route) { launchSingleTop = true }
    }

    /**
     * まとめて再生を始めたら、再生画面を**キューを出した状態で**開く
     * （docs/adr/0067 決定4）。
     *
     * **積むだけで履歴は消さない。** 戻れば元の階層へ帰る。
     * `launchSingleTop` は付けない。すでに再生画面に居るときにここへ来ることは無い
     * （あの画面にはまとめて再生する口が無い）。
     */
    val openPlayerWithQueue: () -> Unit = {
        navController.navigate(Destination.Player(showingQueue = true).route)
    }

    val miniPlayer: @Composable () -> Unit = {
        MiniPlayer(
            state = playbackState,
            artworkUrl = playbackState.currentTrack?.let(playbackViewModel::coverUrlOf),
            onToggle = playbackViewModel::toggle,
            onSkipNext = playbackViewModel::skipToNext,
            onExpand = { navController.navigate(Destination.Player().route) },
            // 右スワイプで片付ける。止めることと消すことを分けない（docs/adr/0023）。
            onDismiss = playbackViewModel::stopAndClear,
        )
    }

    NavHost(navController = navController, startDestination = start.route) {
        composable(Destination.Splash.route) {
            com.mixednuts.nutplayer.ui.component.LoadingIndicator()
        }

        composable(Destination.ServerSetup.route) {
            ServerSetupScreen(
                // **入口が2つある**（初回起動と設定画面。docs/adr/0030）。
                // 設定から来たなら戻すだけでよく、ログイン画面へ送ると
                // ログイン済みの利用者が入力画面に取り残される。
                // 接続先が実際に変わった場合はログアウトされるので、
                // セッション喪失の監視がログイン画面へ送ってくれる。
                onConfigured = {
                    if (navController.previousBackStackEntry != null) {
                        navController.popBackStack()
                    } else {
                        navController.navigate(Destination.Login.route) {
                            popUpTo(Destination.ServerSetup.route) { inclusive = true }
                        }
                    }
                },
                onUserGuideClick = openUserGuide,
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
                onUserGuideClick = openUserGuide,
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
                onArtistClick = { navController.navigate(Destination.ArtistDetail(it).route) },
                onAlbumClick = { navController.navigate(Destination.AlbumDetail(it).route) },
                onPlaylistClick = { navController.navigate(Destination.PlaylistDetail(it).route) },
                onImportPlaylistClick = pickers.openFile,
                onSettingsClick = openSettings,
                coverUrlOf = playbackViewModel::coverUrlOf,
                onQueueStarted = openPlayerWithQueue,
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
                onSettingsClick = openSettings,
                onQueueStarted = openPlayerWithQueue,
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
                onSettingsClick = openSettings,
                coverUrlOf = playbackViewModel::coverUrlOf,
                onQueueStarted = openPlayerWithQueue,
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
                onSettingsClick = openSettings,
                coverUrlOf = playbackViewModel::coverUrlOf,
                onQueueStarted = openPlayerWithQueue,
                bottomBar = miniPlayer,
            )
        }

        composable(
            route = Destination.Player.PATTERN,
            arguments = listOf(
                navArgument(Destination.Player.ARG_SHOWING_QUEUE) {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
        ) { entry ->
            PlayerScreen(
                /*
                 * **戻り先が無ければ剥がさない。**
                 * 剥がしすぎると画面が1枚も無くなり、真っ暗になる（2026-09-14 に実機で踏んだ）。
                 * ジェスチャ側でも二度呼ばないようにしてあるが、**入口でも止める。**
                 */
                onCollapse = {
                    if (navController.previousBackStackEntry != null) {
                        navController.popBackStack()
                    }
                },
                onAudioEffectClick = {
                    navController.navigate(Destination.AudioEffect.route)
                },
                onSettingsClick = openSettings,
                viewModel = playbackViewModel,
                initiallyShowingQueue = entry.arguments
                    ?.getBoolean(Destination.Player.ARG_SHOWING_QUEUE) == true,
            )
        }

        composable(Destination.AudioEffect.route) {
            AudioEffectScreen(onBack = navController::popBackStack)
        }

        composable(Destination.UserGuide.route) {
            UserGuideScreen(onBack = navController::popBackStack)
        }

        composable(Destination.License.route) {
            LicenseScreen(onBack = navController::popBackStack)
        }

        /*
         * 出所の選択（docs/adr/0076 決定7）。
         *
         * **選んだら `RootViewModel` が振り分け直す。** ここで遷移先を
         * 決めないのは、オフラインなら Library・オンラインなら接続先か
         * ログインへ、と判定が分かれるため（判定を1か所に集める）。
         */
        composable(Destination.SourceChooser.route) {
            SourceChooserScreen(
                onChoose = rootViewModel::onSourceChosen,
                savedOfflineRoot = savedOfflineRoot,
            )
        }

        composable(Destination.Settings.route) {
            SettingsScreen(
                onBack = navController::popBackStack,
                onServerClick = {
                    navController.navigate(Destination.ServerSetup.route)
                },
                onAudioEffectClick = {
                    navController.navigate(Destination.AudioEffect.route)
                },
                onUserGuideClick = openUserGuide,
                onLicenseClick = { navController.navigate(Destination.License.route) },
                // 出所を選び直す（docs/adr/0076 決定7）。
                onSourceClick = { navController.navigate(Destination.SourceChooser.route) },
                onLoggedOut = {
                    navController.navigate(Destination.Login.route) {
                        popUpTo(0) { inclusive = true }
                    }
                },
            )
        }
    }
}
