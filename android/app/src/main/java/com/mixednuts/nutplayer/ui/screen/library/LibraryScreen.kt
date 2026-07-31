package com.mixednuts.nutplayer.ui.screen.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.SeriesName
import com.mixednuts.nutplayer.ui.component.ErrorBanner
import com.mixednuts.nutplayer.ui.component.LoadingIndicator
import com.mixednuts.nutplayer.ui.screen.library.component.AlbumList
import com.mixednuts.nutplayer.ui.screen.library.component.ArtistList
import com.mixednuts.nutplayer.ui.screen.library.component.SeriesList

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onSeriesClick: (SeriesName) -> Unit,
    onArtistClick: (ArtistName) -> Unit,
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
                        text = { Text(entry.label) },
                    )
                }
            }

            when (val current = state) {
                LibraryUiState.Loading -> LoadingIndicator()
                is LibraryUiState.Ready -> when (tab) {
                    LibraryTab.ARTISTS -> ArtistList(current.artists, onArtistClick)
                    LibraryTab.ALBUMS -> AlbumList(current.albums, coverUrlOf, onAlbumClick)
                    LibraryTab.SERIES -> SeriesList(current.series, onSeriesClick)
                }
            }
        }
    }
}
