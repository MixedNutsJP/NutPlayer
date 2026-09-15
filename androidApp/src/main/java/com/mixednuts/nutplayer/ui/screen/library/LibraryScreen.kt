package com.mixednuts.nutplayer.ui.screen.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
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
import com.mixednuts.nutplayer.ui.component.SettingsAction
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
    /**
     * まとめて再生を始めたとき（docs/adr/0067 決定4）。
     *
     * **曲を1つ押したときは呼ばない。** 選んだ本人は何が載ったかを知っている。
     */
    onQueueStarted: () -> Unit,
    bottomBar: @Composable () -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val syncError by viewModel.syncError.collectAsStateWithLifecycle()
    val syncNotice by viewModel.syncNotice.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val tab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val createdPlaylist by viewModel.createdPlaylist.collectAsStateWithLifecycle()
    val folderPath by viewModel.folderPath.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }

    // タブとページは同じものを指す。**どちらを操作しても他方が追従する。**
    val pagerState = rememberPagerState(initialPage = tab.ordinal) { LibraryTab.entries.size }

    LaunchedEffect(tab) {
        if (pagerState.currentPage != tab.ordinal) pagerState.animateScrollToPage(tab.ordinal)
    }
    // **確定したページだけを拾う**（currentPage だと指を動かしている途中で発火する）。
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .collect { viewModel.onTabSelected(LibraryTab.entries[it]) }
    }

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
                    /*
                     * **サーバへ足した曲を、開いたまま取り込むための口**（docs/adr/0061）。
                     * これが無いと、同期は起動時にしか走らない。
                     */
                    IconButton(onClick = viewModel::refresh, enabled = !isRefreshing) {
                        if (isRefreshing) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = "ライブラリを取り込み直す")
                        }
                    }
                    SettingsAction(onSettingsClick)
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

            // **成功しても黙らない**（docs/adr/0061 決定2）。押すまで消えない。
            syncNotice?.let { SyncNotice(it, onDismiss = viewModel::dismissNotice) }

            // 4つになると等分割の TabRow では「アーティスト」「プレイリスト」が
            // 2行に折り返す（実機の外側ディスプレイで確認）。
            // ScrollableTabRow は各タブが必要な幅を取り、余れば横スクロールになる。
            ScrollableTabRow(selectedTabIndex = pagerState.currentPage, edgePadding = 0.dp) {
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
                // **端のジェスチャを奪わない。** systemGestureExclusion を付けないので、
                // 画面端から始めたスワイプは OS の戻るジェスチャが持っていく（docs/adr/0032）。
                is LibraryUiState.Ready -> HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                ) { page -> when (LibraryTab.entries[page]) {
                    LibraryTab.ARTISTS -> ArtistList(current.artists, onArtistClick)
                    LibraryTab.ALBUMS -> AlbumList(current.albums, coverUrlOf, onAlbumClick)
                    LibraryTab.FOLDERS -> FolderList(
                        path = folderPath,
                        nodes = current.folders.childrenOf(folderPath),
                        onEnter = viewModel::onFolderEnter,
                        onPlay = viewModel::onFolderTrackClick,
                        onPlayFolder = {
                            viewModel.onFolderPlay()
                            onQueueStarted()
                        },
                        onShuffle = {
                            viewModel.onFolderShuffle()
                            onQueueStarted()
                        },
                        savedScrollOf = viewModel::folderScrollOf,
                        onScrollRecorded = viewModel::onFolderScrollRecorded,
                    )
                    LibraryTab.PLAYLISTS -> PlaylistList(
                        playlists = current.playlists,
                        onPlaylistClick = onPlaylistClick,
                        onCreateClick = { creating = true },
                        onImportClick = onImportPlaylistClick,
                    )
                } }
            }
        }
    }
}

/**
 * 取り込みの結果（docs/adr/0061 決定2）。
 *
 * **`ErrorBanner` と同じ場所に、違う色で出す。** 失敗と成功が同じ見た目だと
 * どちらが起きたのか読み違える。押すまで消さないのは、
 * 一瞬で消えると見逃すため（プレイリストの取り込み結果と同じ扱い。docs/08 §6）。
 */
@Composable
private fun SyncNotice(message: String, onDismiss: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss) { Text("閉じる") }
        }
    }
}
