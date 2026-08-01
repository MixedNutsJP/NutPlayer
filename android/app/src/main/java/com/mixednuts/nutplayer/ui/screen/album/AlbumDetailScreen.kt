package com.mixednuts.nutplayer.ui.screen.album

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.ui.component.Artwork
import com.mixednuts.nutplayer.ui.component.EmptyMessage
import com.mixednuts.nutplayer.ui.component.AddToPlaylistSheet
import com.mixednuts.nutplayer.ui.component.HighResBadge
import com.mixednuts.nutplayer.ui.component.LoadingIndicator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumDetailScreen(
    onBack: () -> Unit,
    coverUrlOf: (Track) -> String?,
    bottomBar: @Composable () -> Unit,
    viewModel: AlbumDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val head = (state as? AlbumDetailUiState.Ready)?.tracks?.firstOrNull()

    // 追加対象。null ならシートを出さない。曲単位とアルバム単位を同じ口で扱う。
    var pendingTracks by remember { mutableStateOf<List<Track>?>(null) }

    pendingTracks?.let { tracks ->
        AddToPlaylistSheet(
            tracks = { tracks },
            onDismiss = { pendingTracks = null },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = head?.albumTitle ?: "アルバム",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
                actions = {
                    (state as? AlbumDetailUiState.Ready)?.tracks
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { tracks ->
                            AlbumMenu(onAddAll = { pendingTracks = tracks })
                        }
                },
            )
        },
        bottomBar = bottomBar,
        // 既定の systemBars は displayCutout を含まない（docs/06 §5.5、adr/0020）。
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { inner ->
        when (val current = state) {
            AlbumDetailUiState.Loading -> LoadingIndicator(Modifier.padding(inner))
            is AlbumDetailUiState.Ready -> {
                if (current.tracks.isEmpty()) {
                    EmptyMessage("曲がありません。", Modifier.padding(inner))
                    return@Scaffold
                }
                LazyColumn(modifier = Modifier.fillMaxSize().padding(inner)) {
                    item {
                        AlbumHeader(
                            track = current.tracks.first(),
                            trackCount = current.tracks.size,
                            coverUrl = coverUrlOf(current.tracks.first()),
                            onPlay = { viewModel.play() },
                            onShuffle = { viewModel.playShuffled() },
                        )
                    }
                    items(current.tracks, key = { it.id.value }) { track ->
                        TrackRow(
                            track = track,
                            onClick = { viewModel.play(track.id) },
                            onAddToPlaylist = { pendingTracks = listOf(track) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumHeader(
    track: Track,
    trackCount: Int,
    coverUrl: String?,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Artwork(
            url = coverUrl,
            contentDescription = track.albumTitle,
            modifier = Modifier.size(200.dp),
        )
        Text(track.albumTitle, style = MaterialTheme.typography.titleLarge)
        Text(
            text = "${track.albumArtist.value} ・ ${trackCount}曲",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onPlay) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text("再生", modifier = Modifier.padding(start = 8.dp))
            }
            // シャッフルは「ここから始めたい」ではなく「まとめて聴きたい」操作なので、
            // 曲行のタップとは別に口を用意する。
            OutlinedButton(onClick = onShuffle) {
                Icon(Icons.Filled.Shuffle, contentDescription = null)
                Text("シャッフル再生", modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun TrackRow(track: Track, onClick: () -> Unit, onAddToPlaylist: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = track.trackNumber?.toString().orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(width = 24.dp, height = 20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // 実演者はアルバムアーティストと違うことがある（声優連名など）。
            if (track.artist.isNotBlank() && track.artist != track.albumArtist.value) {
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (track.quality.isHighResolution) {
            HighResBadge()
        }
        Text(
            text = formatDuration(track.durationSeconds),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TrackMenu(onAddToPlaylist = onAddToPlaylist)
    }
}

/** 曲単位の追加。行のタップは再生に使うので、メニューに分ける。 */
@Composable
private fun TrackMenu(onAddToPlaylist: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }

    IconButton(onClick = { expanded = true }) {
        Icon(Icons.Filled.MoreVert, contentDescription = "この曲のメニュー")
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        DropdownMenuItem(
            text = { Text("プレイリストに追加") },
            onClick = {
                expanded = false
                onAddToPlaylist()
            },
        )
    }
}

/** アルバム全曲の追加。 */
@Composable
private fun AlbumMenu(onAddAll: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }

    IconButton(onClick = { expanded = true }) {
        Icon(Icons.Filled.MoreVert, contentDescription = "アルバムのメニュー")
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        DropdownMenuItem(
            text = { Text("全曲をプレイリストに追加") },
            onClick = {
                expanded = false
                onAddAll()
            },
        )
    }
}

private fun formatDuration(seconds: Double): String {
    val total = seconds.toInt()
    return "%d:%02d".format(total / 60, total % 60)
}
