package com.mixednuts.nutplayer.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.domain.playback.PlaybackState

/**
 * 一覧と詳細の下端に常駐するプレーヤー。
 *
 * 何も再生していないときは表示しない。
 */
@Composable
fun MiniPlayer(
    state: PlaybackState,
    artworkUrl: String?,
    onToggle: () -> Unit,
    onSkipNext: () -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = state.currentTrack ?: return

    Surface(
        modifier = modifier
            .fillMaxWidth()
            // MainActivity が enableEdgeToEdge しているため、描画領域は自分で避ける。
            // **Scaffold は bottomBar にインセットを適用しない**（bottomBar 側の責務）。
            // systemBars では displayCutout を含まないので safeDrawing を使う。
            // Flip6 のカバー画面は右下に切り欠きがあり、既定のままだと
            // 一時停止・次の曲がその下に潜り込んで押せない（docs/adr/0020）。
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                ),
            ),
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onExpand)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Artwork(
                url = artworkUrl,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
            )
            TwoLineText(
                primary = track.title,
                secondary = track.artist.ifBlank { track.albumArtist.value },
                modifier = Modifier.weight(1f),
            )
            if (state is PlaybackState.Buffering) {
                LinearProgressIndicator(modifier = Modifier.size(width = 24.dp, height = 2.dp))
            } else {
                IconButton(onClick = onToggle) {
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
                    )
                }
            }
            IconButton(onClick = onSkipNext) {
                Icon(Icons.Filled.SkipNext, contentDescription = "次の曲")
            }
        }
    }
}
