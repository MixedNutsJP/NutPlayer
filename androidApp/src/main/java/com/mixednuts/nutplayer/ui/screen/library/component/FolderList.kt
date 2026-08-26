package com.mixednuts.nutplayer.ui.screen.library.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.domain.folder.FolderNode
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.ui.screen.library.FolderScroll
import com.mixednuts.nutplayer.ui.component.EmptyMessage
import com.mixednuts.nutplayer.ui.component.TwoLineText

/**
 * NAS の実フォルダ階層（docs/adr/0018）。
 *
 * **同じ画面で潜る。** 階層が1〜4と一定でないため、画面種別を階層ごとに分けられない。
 * 現在位置はパンくずで示す。
 */
@Composable
fun FolderList(
    path: String,
    nodes: List<FolderNode>,
    onEnter: (String) -> Unit,
    onPlay: (TrackId) -> Unit,
    onPlayFolder: () -> Unit,
    onShuffle: () -> Unit,
    savedScrollOf: (String) -> FolderScroll?,
    onScrollRecorded: (String, FolderScroll) -> Unit,
) {
    val listState = rememberLazyListState()

    // 潜る / 戻るでパスが変わったら、そのフォルダを前に見ていた位置へ戻す。
    // 記録が無ければ先頭から。**同じ LazyColumn を使い回すので、
    // 何もしないと前のフォルダのスクロール量がそのまま残る。**
    LaunchedEffect(path) {
        val saved = savedScrollOf(path)
        listState.scrollToItem(saved?.index ?: 0, saved?.offset ?: 0)
    }

    // 離れる瞬間に記録する。パスが変わると古い方の onDispose が走る。
    DisposableEffect(path) {
        onDispose {
            onScrollRecorded(
                path,
                FolderScroll(
                    index = listState.firstVisibleItemIndex,
                    offset = listState.firstVisibleItemScrollOffset,
                ),
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        /*
         * フォルダには画面ヘッダが無いので、まとめて聴く口をパンくず行に置く
         * （docs/adr/0059）。
         *
         * **最上位でも出す。** 以前は `path.isNotEmpty()` で行ごと消していたため、
         * 最上位に置き場が無く**全曲シャッフルに到達できなかった。**
         * パンくずは元から「ホーム + 段」の形なので、最上位はホームだけが残る。
         */
        /*
         * **鳴らすものが無ければ押せなくする。** 同期前の最上位は空で、
         * 押しても何も起きない場所になる（Windows 版も同じ条件で出し分ける）。
         */
        val hasTracks = nodes.sumOf {
            when (it) {
                is FolderNode.Directory -> it.trackCount
                is FolderNode.Song -> 1
            }
        } > 0

        Row(verticalAlignment = Alignment.CenterVertically) {
            Breadcrumb(path, onEnter, modifier = Modifier.weight(1f))
            // **再生が先、シャッフルが後。** アルバム画面・Windows 版と同じ並び。
            IconButton(onClick = onPlayFolder, enabled = hasTracks) {
                Icon(Icons.Filled.PlayArrow, contentDescription = descriptionOf(path, "再生"))
            }
            IconButton(onClick = onShuffle, enabled = hasTracks) {
                Icon(Icons.Filled.Shuffle, contentDescription = descriptionOf(path, "シャッフル再生"))
            }
        }
        HorizontalDivider()

        if (nodes.isEmpty()) {
            EmptyMessage(
                if (path.isEmpty()) {
                    "フォルダ情報がありません。サーバの同期をお待ちください。"
                } else {
                    "このフォルダは空です。"
                },
            )
            return@Column
        }

        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            items(nodes, key = { keyOf(it) }) { node ->
                when (node) {
                    is FolderNode.Directory -> DirectoryRow(node, onEnter)
                    is FolderNode.Song -> SongRow(node, onPlay)
                }
            }
        }
    }
}

/**
 * 読み上げ用の文言。**最上位とフォルダの中で対象が違う**ので言い分ける。
 * 「このフォルダを再生」と読まれても、最上位では何を指すのか分からない。
 */
private fun descriptionOf(path: String, action: String): String =
    if (path.isEmpty()) "すべての曲を$action" else "このフォルダを$action"

/** `ラブライブ/Aqours/AZALEA` を段ごとに押せる形で出す。 */
@Composable
private fun Breadcrumb(path: String, onEnter: (String) -> Unit, modifier: Modifier = Modifier) {
    val segments = path.split('/').filter { it.isNotEmpty() }

    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Home,
            contentDescription = "最上位へ",
            modifier = Modifier.size(20.dp).clickable { onEnter("") },
        )
        segments.forEachIndexed { index, segment ->
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = segment,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                // 途中の段を押せば戻れる。深く潜っても1タップで上がれる。
                modifier = Modifier.clickable {
                    onEnter(segments.take(index + 1).joinToString("/"))
                },
            )
        }
    }
}

@Composable
private fun DirectoryRow(node: FolderNode.Directory, onEnter: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onEnter(node.path) }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(Icons.Filled.Folder, contentDescription = null)
        TwoLineText(
            primary = node.name,
            secondary = "${node.trackCount}曲",
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SongRow(node: FolderNode.Song, onPlay: (TrackId) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onPlay(node.track.id) }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = node.name,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/** 同名のフォルダと曲が同じ階層にあり得るので、種別を鍵に混ぜる。 */
private fun keyOf(node: FolderNode): String = when (node) {
    is FolderNode.Directory -> "d:${node.path}"
    is FolderNode.Song -> "s:${node.track.id.value}"
}
