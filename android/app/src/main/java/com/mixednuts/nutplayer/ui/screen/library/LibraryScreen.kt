package com.mixednuts.nutplayer.ui.screen.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.Artist
import com.mixednuts.nutplayer.ui.component.Artwork
import com.mixednuts.nutplayer.ui.component.EmptyMessage
import com.mixednuts.nutplayer.ui.component.ErrorBanner
import com.mixednuts.nutplayer.ui.component.HighResBadge
import com.mixednuts.nutplayer.ui.component.LoadingIndicator
import com.mixednuts.nutplayer.ui.component.TwoLineText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onAlbumClick: (AlbumId) -> Unit,
    onSettingsClick: () -> Unit,
    coverUrlOf: (Album) -> String?,
    bottomBar: @Composable () -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val syncError by viewModel.syncError.collectAsStateWithLifecycle()
    val tab by viewModel.selectedTab.collectAsStateWithLifecycle()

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
    ) { inner ->
        Column(modifier = Modifier.fillMaxSize().padding(inner)) {
            // 通信に失敗してもキャッシュは表示したままにする。
            syncError?.let { ErrorBanner(it, onRetry = viewModel::refresh) }

            TabRow(selectedTabIndex = tab.ordinal) {
                LibraryTab.entries.forEach { entry ->
                    Tab(
                        selected = tab == entry,
                        onClick = { viewModel.onTabSelected(entry) },
                        text = {
                            Text(if (entry == LibraryTab.ARTISTS) "アーティスト" else "アルバム")
                        },
                    )
                }
            }

            when (val current = state) {
                LibraryUiState.Loading -> LoadingIndicator()
                is LibraryUiState.Ready -> when (tab) {
                    LibraryTab.ARTISTS -> ArtistList(current.artists)
                    LibraryTab.ALBUMS -> AlbumList(current.albums, coverUrlOf, onAlbumClick)
                }
            }
        }
    }
}

@Composable
private fun ArtistList(artists: List<Artist>) {
    if (artists.isEmpty()) {
        EmptyMessage("アーティストがありません。")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(artists, key = { it.name.value }) { artist ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TwoLineText(
                    primary = artist.name.value,
                    // シリーズはフォルダ由来の別軸。ユニット名との違いが分かるよう併記する。
                    secondary = "${artist.series} ・ ${artist.albumCount}枚 ・ ${artist.trackCount}曲",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun AlbumList(
    albums: List<Album>,
    coverUrlOf: (Album) -> String?,
    onAlbumClick: (AlbumId) -> Unit,
) {
    if (albums.isEmpty()) {
        EmptyMessage("アルバムがありません。")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(albums, key = { it.id.value }) { album ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onAlbumClick(album.id) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Artwork(
                    url = coverUrlOf(album),
                    contentDescription = album.title,
                    modifier = Modifier.size(56.dp),
                )
                TwoLineText(
                    primary = album.title,
                    secondary = "${album.albumArtist.value} ・ ${album.trackCount}曲",
                    modifier = Modifier.weight(1f),
                )
                if (album.isHighResolution) {
                    HighResBadge()
                }
            }
        }
    }
}
