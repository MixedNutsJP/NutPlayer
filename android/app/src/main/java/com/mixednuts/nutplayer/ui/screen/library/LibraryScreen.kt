package com.mixednuts.nutplayer.ui.screen.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.ui.component.ErrorBanner
import com.mixednuts.nutplayer.ui.component.LoadingIndicator
import com.mixednuts.nutplayer.ui.component.NameInputDialog
import com.mixednuts.nutplayer.ui.screen.library.component.AlbumList
import com.mixednuts.nutplayer.ui.screen.library.component.ArtistList
import com.mixednuts.nutplayer.ui.screen.library.component.PlaylistList
import com.mixednuts.nutplayer.ui.screen.library.component.FolderList

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onArtistClick: (ArtistName) -> Unit,
    onAlbumClick: (AlbumId) -> Unit,
    onPlaylistClick: (PlaylistId) -> Unit,
    onImportPlaylistClick: () -> Unit,
    onSettingsClick: () -> Unit,
    coverUrlOf: (Album) -> String?,
    bottomBar: @Composable () -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val syncError by viewModel.syncError.collectAsStateWithLifecycle()
    val tab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val createdPlaylist by viewModel.createdPlaylist.collectAsStateWithLifecycle()
    val folderPath by viewModel.folderPath.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }

    // フォルダを潜っているときは、戻るで1段上がる。
    // アプリを抜けるより「上のフォルダへ」の方が期待に合う。
    BackHandler(enabled = tab == LibraryTab.FOLDERS && folderPath.isNotEmpty()) {
        viewModel.onFolderUp()
    }

    // 作成直後は詳細画面へ送る。曲を足したいから作るのであって、一覧に戻されても困る。
    LaunchedEffect(createdPlaylist) {
        createdPlaylist?.let { id ->
            onPlaylistClick(id)
            viewModel.onCreatedPlaylistHandled()
        }
    }

    if (creating) {
        NameInputDialog(
            title = "プレイリストを作成",
            confirmLabel = "作成",
            onConfirm = viewModel::onCreatePlaylist,
            onDismiss = { creating = false },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("ライブラリ") },
                actions = {
                    IconButton(onClick = onSettingsClick) {
                        Icon(Icons.Filled.Settings, contentDescription = "設定")
                    }
                },
            )
        },
        bottomBar = bottomBar,
        // 既定の systemBars は displayCutout を含まない（docs/06 §5.5、adr/0020）。
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { inner ->
        Column(modifier = Modifier.fillMaxSize().padding(inner)) {
            // 通信に失敗してもキャッシュは表示したままにする。
            syncError?.let { ErrorBanner(it, onRetry = viewModel::refresh) }

            // 4つになると等分割の TabRow では「アーティスト」「プレイリスト」が
            // 2行に折り返す（実機の外側ディスプレイで確認）。
            // ScrollableTabRow は各タブが必要な幅を取り、余れば横スクロールになる。
            ScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 0.dp) {
                LibraryTab.entries.forEach { entry ->
                    Tab(
                        selected = tab == entry,
                        onClick = { viewModel.onTabSelected(entry) },
                        text = { Text(entry.label, maxLines = 1) },
                    )
                }
            }

            when (val current = state) {
                LibraryUiState.Loading -> LoadingIndicator()
                is LibraryUiState.Ready -> when (tab) {
                    LibraryTab.ARTISTS -> ArtistList(current.artists, onArtistClick)
                    LibraryTab.ALBUMS -> AlbumList(current.albums, coverUrlOf, onAlbumClick)
                    LibraryTab.FOLDERS -> FolderList(
                        path = folderPath,
                        nodes = current.folders.childrenOf(folderPath),
                        onEnter = viewModel::onFolderEnter,
                        onPlay = viewModel::onFolderTrackClick,
                        onShuffle = viewModel::onFolderShuffle,
                        savedScrollOf = viewModel::folderScrollOf,
                        onScrollRecorded = viewModel::onFolderScrollRecorded,
                    )
                    LibraryTab.PLAYLISTS -> PlaylistList(
                        playlists = current.playlists,
                        onPlaylistClick = onPlaylistClick,
                        onCreateClick = { creating = true },
                        onImportClick = onImportPlaylistClick,
                    )
                }
            }
        }
    }
}
