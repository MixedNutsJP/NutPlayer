package com.mixednuts.nutplayer.ui.screen.artist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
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
import com.mixednuts.nutplayer.ui.component.EmptyMessage
import com.mixednuts.nutplayer.ui.component.LoadingIndicator
import com.mixednuts.nutplayer.ui.component.SettingsAction
import com.mixednuts.nutplayer.ui.component.albumItems

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistDetailScreen(
    onBack: () -> Unit,
    onAlbumClick: (AlbumId) -> Unit,
    onSettingsClick: () -> Unit,
    coverUrlOf: (Album) -> String?,
    /** まとめて再生を始めたとき（docs/adr/0067 決定4）。 */
    onQueueStarted: () -> Unit,
    bottomBar: @Composable () -> Unit,
    viewModel: ArtistDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        // 追加のクエリを撃たず、route の引数からそのまま出す。
                        text = viewModel.artistName.value,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
                actions = { SettingsAction(onSettingsClick) },
            )
        },
        bottomBar = bottomBar,
        // 既定の systemBars は displayCutout を含まない（docs/06 §5.5、adr/0020）。
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { inner ->
        when (val current = state) {
            ArtistDetailUiState.Loading -> LoadingIndicator(Modifier.padding(inner))
            is ArtistDetailUiState.Ready -> {
                if (current.albums.isEmpty()) {
                    EmptyMessage("アルバムがありません。", Modifier.padding(inner))
                    return@Scaffold
                }
                LazyColumn(modifier = Modifier.fillMaxSize().padding(inner)) {
                    item {
                        ArtistActions(
                            onPlay = {
                                viewModel.play()
                                onQueueStarted()
                            },
                            onShuffle = {
                                viewModel.playShuffled()
                                onQueueStarted()
                            },
                        )
                    }
                    albumItems(current.albums, coverUrlOf, onAlbumClick)
                }
            }
        }
    }
}

/**
 * アーティストをまとめて聴く導線（docs/adr/0058）。
 *
 * **アルバムへ入らないと始められなかった。** 「このアーティストを流す」は
 * アルバムを選ぶより大まかな操作で、間に1段挟むのは操作として重い。
 *
 * 並びと文言は [AlbumDetailScreen] の見出しと**同じにする。**
 * 画面ごとに違うと、どちらがどちらか覚え直すことになる。
 */
@Composable
private fun ArtistActions(onPlay: () -> Unit, onShuffle: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Button(onClick = onPlay) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null)
            Text("再生", modifier = Modifier.padding(start = 8.dp))
        }
        OutlinedButton(onClick = onShuffle) {
            Icon(Icons.Filled.Shuffle, contentDescription = null)
            Text("シャッフル再生", modifier = Modifier.padding(start = 8.dp))
        }
    }
}
