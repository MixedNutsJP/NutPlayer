package com.mixednuts.nutplayer.ui.screen.playlist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mixednuts.nutplayer.domain.model.Playlist
import com.mixednuts.nutplayer.domain.model.PlaylistEntry
import com.mixednuts.nutplayer.ui.component.EmptyMessage
import com.mixednuts.nutplayer.ui.component.LoadingIndicator
import com.mixednuts.nutplayer.ui.component.NameInputDialog
import com.mixednuts.nutplayer.ui.component.ReorderableColumn
import com.mixednuts.nutplayer.ui.component.SettingsAction
import com.mixednuts.nutplayer.ui.component.TwoLineText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    onBack: () -> Unit,
    onExportClick: (Playlist) -> Unit,
    onSettingsClick: () -> Unit,
    /** まとめて再生を始めたとき（docs/adr/0067 決定4）。 */
    onQueueStarted: () -> Unit,
    bottomBar: @Composable () -> Unit,
    viewModel: PlaylistDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }

    val current = state
    val playlist = (current as? PlaylistDetailUiState.Ready)?.playlist

    if (renaming && playlist != null) {
        NameInputDialog(
            title = "名前を変更",
            initialName = playlist.name,
            confirmLabel = "変更",
            onConfirm = viewModel::onRename,
            onDismiss = { renaming = false },
        )
    }

    if (confirmingDelete && playlist != null) {
        DeleteConfirmDialog(
            name = playlist.name,
            onConfirm = {
                viewModel.onDelete()
                onBack()
            },
            onDismiss = { confirmingDelete = false },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(playlist?.name ?: "プレイリスト") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
                actions = {
                    // オーバーフロー ⋮ は常に最も右。歯車はその左に入る（docs/adr/0026）。
                    SettingsAction(onSettingsClick)
                    if (playlist != null) {
                        PlaylistMenu(
                            onRename = { renaming = true },
                            onExport = { onExportClick(playlist) },
                            onDelete = { confirmingDelete = true },
                        )
                    }
                },
            )
        },
        bottomBar = bottomBar,
        // 既定の systemBars は displayCutout を含まない（docs/06 §5.5、adr/0020）。
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { inner ->
        Column(modifier = Modifier.fillMaxSize().padding(inner)) {
            when (current) {
                PlaylistDetailUiState.Loading -> LoadingIndicator()
                PlaylistDetailUiState.NotFound ->
                    EmptyMessage("このプレイリストは削除されています。")
                is PlaylistDetailUiState.Ready -> PlaylistBody(
                    playlist = current.playlist,
                    onPlay = viewModel::onPlay,
                    // 見出しの「再生」「シャッフル再生」だけが**まとめて再生**
                    // （曲行のタップは呼ばない。docs/adr/0067 決定4）。
                    onPlayAll = {
                        viewModel.onPlay(0)
                        onQueueStarted()
                    },
                    onPlayShuffled = {
                        viewModel.onPlayShuffled()
                        onQueueStarted()
                    },
                    onRemove = viewModel::onRemoveEntry,
                    onMove = viewModel::onMove,
                )
            }
        }
    }
}

@Composable
private fun PlaylistBody(
    playlist: Playlist,
    /** 行のタップ。**その曲から**始める。 */
    onPlay: (Int) -> Unit,
    /** 見出しの「再生」。**まとめて**始める（docs/adr/0067 決定4）。 */
    onPlayAll: () -> Unit,
    onPlayShuffled: () -> Unit,
    onRemove: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
) {
    if (playlist.entries.isEmpty()) {
        EmptyMessage("曲がありません。アルバムやプレイヤーから追加できます。")
        return
    }

    // 行のタップは「その曲から」なので、先頭から / シャッフルで始める口を別に置く。
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Button(onClick = onPlayAll) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null)
            Text("再生", modifier = Modifier.padding(start = 8.dp))
        }
        OutlinedButton(onClick = onPlayShuffled) {
            Icon(Icons.Filled.Shuffle, contentDescription = null)
            Text("シャッフル再生", modifier = Modifier.padding(start = 8.dp))
        }
    }

    // 解決できない曲があることを最初に伝える。曲数だけ見て「減った」と思わせない。
    if (playlist.missingCount > 0) {
        Text(
            text = "${playlist.missingCount}曲がライブラリにありません（再生できません）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        HorizontalDivider()
    }

    ReorderableColumn(
        items = playlist.entries,
        // position は 0..n-1 の隙間なしなので鍵として一意（docs/08 §1.2）。
        keyOf = { it.position },
        onMove = onMove,
    ) { _, entry, isDragging ->
        EntryRow(
            entry = entry,
            isDragging = isDragging,
            onPlay = { onPlay(entry.position) },
            onRemove = { onRemove(entry.position) },
        )
    }
}

@Composable
private fun EntryRow(
    entry: PlaylistEntry,
    isDragging: Boolean,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 掴んでいる間だけ浮かせる。どの行を動かしているか分かるようにする。
            .graphicsLayer { alpha = if (isDragging) 0.6f else 1f }
            .clickable(enabled = entry.isPlayable, onClick = onPlay)
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TwoLineText(
            primary = entry.displayTitle,
            secondary = entry.track?.artist ?: "ライブラリにありません",
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onRemove) {
            Icon(Icons.Filled.Delete, contentDescription = "この曲を外す")
        }
        // 長押しで掴めることを示す。掴む場所を絞らないと、スクロールと競合する。
        Icon(
            imageVector = Icons.Filled.DragHandle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 16.dp),
        )
    }
}

@Composable
private fun PlaylistMenu(
    onRename: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    IconButton(onClick = { expanded = true }) {
        Icon(Icons.Filled.MoreVert, contentDescription = "メニュー")
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        DropdownMenuItem(
            text = { Text("名前を変更") },
            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
            onClick = {
                expanded = false
                onRename()
            },
        )
        DropdownMenuItem(
            text = { Text("M3U に書き出す") },
            onClick = {
                expanded = false
                onExport()
            },
        )
        DropdownMenuItem(
            text = { Text("削除") },
            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
            onClick = {
                expanded = false
                onDelete()
            },
        )
    }
}

/**
 * 削除は確認を挟む。**サーバに複製が無いので取り消せない**（docs/adr/0015）。
 */
@Composable
private fun DeleteConfirmDialog(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("「$name」を削除しますか？") },
        text = { Text("この端末にしか保存されていないため、元に戻せません。") },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onConfirm()
                },
            ) {
                Text("削除")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("キャンセル") } },
    )
}
