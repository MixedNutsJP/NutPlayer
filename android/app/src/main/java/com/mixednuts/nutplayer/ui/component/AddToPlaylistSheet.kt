package com.mixednuts.nutplayer.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.Track

/**
 * 「プレイリストに追加」の共通シート。
 *
 * 導線は4か所（アルバム詳細のトラック行 / アルバム全曲 / プレイヤー / フォルダ全曲）
 * あるので、**シートを共有して追加のたびに同じ操作感にする**（docs/03 §6）。
 *
 * [tracks] を遅延評価にしているのは、アルバム全曲のように
 * **シートを開くまで取りに行きたくない**場合があるため。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    tracks: suspend () -> List<Track>,
    onDismiss: () -> Unit,
    viewModel: AddToPlaylistViewModel = hiltViewModel(),
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }

    if (creating) {
        NameInputDialog(
            title = "プレイリストを作成して追加",
            confirmLabel = "作成",
            onConfirm = { name -> viewModel.createAndAdd(name, tracks, onDismiss) },
            onDismiss = { creating = false },
        )
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            text = "プレイリストに追加",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { creating = true }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Text("新しいプレイリスト", modifier = Modifier.padding(start = 16.dp))
        }
        HorizontalDivider()

        if (playlists.isEmpty()) {
            Text(
                text = "まだプレイリストがありません。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            return@ModalBottomSheet
        }

        // 固定 320dp だと、Flip6 のカバー画面（339dp）ではシートが画面を覆い尽くす。
        // 画面高の半分を上限にして、下の内容が必ず見えるようにする（docs/adr/0020）。
        // ここは BoxWithConstraints を使えない。シートの中で測ると
        // **シート自身の大きさ**が返り、画面の大きさが分からないため。
        val maxListHeight = (LocalConfiguration.current.screenHeightDp * SHEET_LIST_MAX_FRACTION)
            .dp
            .coerceAtMost(SHEET_LIST_MAX_HEIGHT)

        LazyColumn(modifier = Modifier.heightIn(max = maxListHeight)) {
            items(playlists, key = { it.id.value }) { playlist ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.add(playlist.id, tracks, onDismiss) }
                        .padding(16.dp),
                ) {
                    Text(playlist.name, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "${playlist.trackCount}曲",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** シートが画面を覆い尽くさない高さ。下の内容が見えていた方が文脈を失わない。 */
private val SHEET_LIST_MAX_HEIGHT = 320.dp

/** 画面がこれより低いときは、固定値ではなく画面高に追随させる。 */
private const val SHEET_LIST_MAX_FRACTION = 0.5f
