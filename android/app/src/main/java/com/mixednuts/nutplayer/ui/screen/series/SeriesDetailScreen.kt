package com.mixednuts.nutplayer.ui.screen.series

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.ui.component.EmptyMessage
import com.mixednuts.nutplayer.ui.component.LoadingIndicator
import com.mixednuts.nutplayer.ui.component.albumItems

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeriesDetailScreen(
    onBack: () -> Unit,
    onArtistClick: (ArtistName) -> Unit,
    onAlbumClick: (AlbumId) -> Unit,
    coverUrlOf: (Album) -> String?,
    bottomBar: @Composable () -> Unit,
    viewModel: SeriesDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = viewModel.series.value,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
            )
        },
        bottomBar = bottomBar,
    ) { inner ->
        when (val current = state) {
            SeriesDetailUiState.Loading -> LoadingIndicator(Modifier.padding(inner))
            is SeriesDetailUiState.Ready -> {
                if (current.albums.isEmpty()) {
                    EmptyMessage("アルバムがありません。", Modifier.padding(inner))
                    return@Scaffold
                }
                LazyColumn(modifier = Modifier.fillMaxSize().padding(inner)) {
                    if (current.showsArtistChips) {
                        item {
                            ArtistChips(current.artists, onArtistClick)
                        }
                    }
                    albumItems(current.albums, coverUrlOf, onAlbumClick)
                }
            }
        }
    }
}

/**
 * 横スクロールにするのは、ボカロ系のように12組を含むシリーズがあるため。
 * 縦に積むとアルバムが画面外へ押し出される。
 */
@Composable
private fun ArtistChips(artists: List<ArtistName>, onArtistClick: (ArtistName) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(artists.size, key = { artists[it].value }) { index ->
            val artist = artists[index]
            AssistChip(
                onClick = { onArtistClick(artist) },
                label = { Text(artist.value, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}
