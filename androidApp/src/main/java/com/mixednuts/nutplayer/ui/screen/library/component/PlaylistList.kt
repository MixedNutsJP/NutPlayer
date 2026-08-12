package com.mixednuts.nutplayer.ui.screen.library.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.PlaylistSummary
import com.mixednuts.nutplayer.ui.component.TwoLineText

@Composable
fun PlaylistList(
    playlists: List<PlaylistSummary>,
    onPlaylistClick: (PlaylistId) -> Unit,
    onCreateClick: () -> Unit,
    onImportClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = onCreateClick, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text("新規作成", modifier = Modifier.padding(start = 8.dp))
            }
            OutlinedButton(onClick = onImportClick, modifier = Modifier.weight(1f)) {
                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null)
                Text("読み込み", modifier = Modifier.padding(start = 8.dp))
            }
        }

        if (playlists.isEmpty()) {
            EmptyPlaylists()
            return@Column
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(playlists, key = { it.id.value }) { playlist ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPlaylistClick(playlist.id) }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TwoLineText(
                        primary = playlist.name,
                        secondary = "${playlist.trackCount}曲",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/**
 * 空のときに**退避手段であること**を伝える。
 *
 * プレイリストはサーバに複製が無く、端末を初期化すると消える（docs/adr/0015）。
 * 使い始める前にその性質を知らせておかないと、失ってから気づくことになる。
 */
@Composable
private fun EmptyPlaylists() {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "プレイリストがありません。",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "プレイリストはこの端末にだけ保存されます。\n" +
                "端末を初期化すると消えるので、M3U に書き出して退避してください。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}
