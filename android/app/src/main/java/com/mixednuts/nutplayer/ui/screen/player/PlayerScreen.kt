package com.mixednuts.nutplayer.ui.screen.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.ShuffleOn
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mixednuts.nutplayer.domain.playback.PlaybackMode
import com.mixednuts.nutplayer.domain.playback.PlaybackState
import com.mixednuts.nutplayer.ui.component.Artwork
import com.mixednuts.nutplayer.ui.component.EmptyMessage
import com.mixednuts.nutplayer.ui.component.HighResBadge
import com.mixednuts.nutplayer.ui.component.AddToPlaylistSheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    onCollapse: () -> Unit,
    onAudioEffectClick: () -> Unit,
    viewModel: PlaybackViewModel,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val mode by viewModel.mode.collectAsStateWithLifecycle()
    val track = state.currentTrack
    var addingToPlaylist by remember { mutableStateOf(false) }

    if (addingToPlaylist && track != null) {
        AddToPlaylistSheet(
            tracks = { listOf(track) },
            onDismiss = { addingToPlaylist = false },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { },
                navigationIcon = {
                    IconButton(onClick = onCollapse) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "閉じる")
                    }
                },
                actions = {
                    if (track != null) {
                        IconButton(onClick = { addingToPlaylist = true }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                contentDescription = "プレイリストに追加",
                            )
                        }
                    }
                    // 音を聴きながら調整したい場面が多いので、再生画面から直接開く。
                    IconButton(onClick = onAudioEffectClick) {
                        Icon(Icons.Filled.Tune, contentDescription = "オーディオ効果")
                    }
                },
            )
        },
        // 既定の systemBars は displayCutout を含まない（docs/06 §5.5、adr/0020）。
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { inner ->
        if (track == null) {
            EmptyMessage("再生中の曲がありません。", Modifier.padding(inner))
            return@Scaffold
        }

        Column(
            modifier = Modifier.fillMaxSize().padding(inner).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Artwork(
                url = viewModel.coverUrlOf(track),
                contentDescription = track.albumTitle,
                modifier = Modifier.size(280.dp),
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist.ifBlank { track.albumArtist.value },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (track.quality.isHighResolution) HighResBadge()
                    // 音源のスペックを示す。端末が実際にこの品質で出力しているかは別
                    // （多くの端末は 48kHz にリサンプルする）。
                    Text(
                        text = qualityLabel(
                            track.quality.sampleRateHz,
                            track.quality.bitDepth,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            val positionMs = when (val current = state) {
                is PlaybackState.Playing -> current.positionMs
                is PlaybackState.Paused -> current.positionMs
                else -> 0L
            }
            val durationMs = (track.durationSeconds * MILLIS_PER_SECOND).toLong().coerceAtLeast(1L)
            Column(modifier = Modifier.fillMaxWidth()) {
                Slider(
                    value = (positionMs.toFloat() / durationMs).coerceIn(0f, 1f),
                    onValueChange = { viewModel.seekTo((it * durationMs).toLong()) },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(formatMillis(positionMs), style = MaterialTheme.typography.labelSmall)
                    Text(formatMillis(durationMs), style = MaterialTheme.typography.labelSmall)
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = viewModel::skipToPrevious) {
                        Icon(Icons.Filled.SkipPrevious, contentDescription = "前の曲")
                    }
                    IconButton(onClick = viewModel::toggle) {
                        Icon(
                            imageVector = if (state is PlaybackState.Playing) {
                                Icons.Filled.Pause
                            } else {
                                Icons.Filled.PlayArrow
                            },
                            contentDescription = if (state is PlaybackState.Playing) {
                                "一時停止"
                            } else {
                                "再生"
                            },
                            modifier = Modifier.size(48.dp),
                        )
                    }
                    IconButton(onClick = viewModel::skipToNext) {
                        Icon(Icons.Filled.SkipNext, contentDescription = "次の曲")
                    }
                    PlaybackModeButton(mode = mode, onCycle = viewModel::cycleMode)
                }

                // アイコンだけでは5状態を見分けられない（Shuffle と ShuffleOn はほぼ同じ絵）。
                // 名前を常時出せば曖昧さが消え、タップの結果もその場で確認できる。
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * 再生モードを巡回させる1ボタン（docs/adr/0019）。
 *
 * シャッフルとリピートでボタンを分けないのは、この画面に横幅の余裕が無いため。
 */
@Composable
private fun PlaybackModeButton(mode: PlaybackMode, onCycle: () -> Unit) {
    IconButton(onClick = onCycle) {
        Icon(
            imageVector = when (mode) {
                PlaybackMode.SEQUENTIAL, PlaybackMode.REPEAT_ALL -> Icons.Filled.Repeat
                PlaybackMode.REPEAT_ONE -> Icons.Filled.RepeatOne
                PlaybackMode.SHUFFLE -> Icons.Filled.Shuffle
                PlaybackMode.SHUFFLE_REPEAT_ALL,
                PlaybackMode.SHUFFLE_REPEAT_ONE,
                -> Icons.Filled.ShuffleOn
            },
            // 順再生だけ薄くする。「何も効いていない」ことを色で示す。
            tint = if (mode == PlaybackMode.SEQUENTIAL) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.primary
            },
            contentDescription = "再生モード: ${mode.label}",
        )
    }
}

private const val MILLIS_PER_SECOND = 1000

private fun qualityLabel(sampleRateHz: Int, bitDepth: Int?): String {
    val khz = "%.1f".format(sampleRateHz / 1000.0).removeSuffix(".0")
    return if (bitDepth == null) "${khz}kHz" else "${khz}kHz / ${bitDepth}bit"
}

private fun formatMillis(millis: Long): String {
    val total = (millis / MILLIS_PER_SECOND).toInt()
    return "%d:%02d".format(total / 60, total % 60)
}
