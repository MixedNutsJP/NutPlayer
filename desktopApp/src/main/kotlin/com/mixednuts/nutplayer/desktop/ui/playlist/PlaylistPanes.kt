package com.mixednuts.nutplayer.desktop.ui.playlist

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.desktop.ui.component.HighResBadge
import com.mixednuts.nutplayer.desktop.ui.component.rememberSelfRemovingClick
import com.mixednuts.nutplayer.domain.model.Playlist
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.PlaylistSummary
import kotlinx.coroutines.launch

/**
 * プレイリストの2面（docs/adr/0055）。
 *
 * **左が「入れ物」、右が「曲」。** 他の軸と同じ形にしてある（docs/adr/0047 決定1）。
 */
@Composable
fun RowScope.PlaylistPanes(presenter: PlaylistPresenter) {
    val playlists by presenter.playlists.collectAsState()
    val current by presenter.current.collectAsState()
    val selected by presenter.selected.collectAsState()
    val notice by presenter.notice.collectAsState()

    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
        PlaylistList(
            playlists = playlists,
            selectedId = selected,
            notice = notice,
            onSelect = presenter::select,
            onCreate = presenter::create,
            onImport = { M3uFileDialog.open()?.let(presenter::import) },
        )
    }
    VerticalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
        PlaylistDetail(playlist = current, presenter = presenter)
    }
}

@Composable
private fun PlaylistList(
    playlists: List<PlaylistSummary>,
    selectedId: PlaylistId?,
    notice: String?,
    onSelect: (PlaylistId) -> Unit,
    onCreate: (String) -> Unit,
    onImport: () -> Unit,
) {
    // 入力中の名前は開いている間だけの値なので Composable に閉じる（docs/06 §1.2）。
    var name by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text("新しいプレイリスト") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Action("作る") {
                onCreate(name)
                name = ""
            }
            Action("取り込み", onClick = onImport)
        }

        // **取り込みの結果はここに残す。** 何曲入って何曲入らなかったかは
        // 一度出して消えると確かめようがない（docs/08 §6）。
        notice?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 8.dp),
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

        if (playlists.isEmpty()) {
            Text(
                text = "まだありません。名前を入れて作成するか、M3U を取り込めます。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            return@Column
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(playlists, key = { it.id.value }) { playlist ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (playlist.id == selectedId) {
                                MaterialTheme.colorScheme.surfaceVariant
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                        )
                        .clickable { onSelect(playlist.id) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${playlist.trackCount} 曲",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
        }
    }
}

@Composable
private fun PlaylistDetail(playlist: Playlist?, presenter: PlaylistPresenter) {
    if (playlist == null) {
        Text(
            text = "左から選びます。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
        return
    }

    val scope = rememberCoroutineScope()
    var renaming by remember(playlist.id) { mutableStateOf(playlist.name) }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextField(
                    value = renaming,
                    onValueChange = { renaming = it },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Action("名前を変える") { presenter.rename(playlist.id, renaming) }
            }

            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Action("再生") { presenter.play(playlist.id, startAt = 0) }
                Action("シャッフル") { presenter.playShuffled(playlist.id) }
                Action("書き出し") {
                    scope.launch {
                        val suggested = presenter.suggestedFileName(playlist.id)
                        M3uFileDialog.save(suggested)?.let { presenter.export(playlist.id, it) }
                    }
                }
                Action("削除") { presenter.delete(playlist.id) }
            }

            /*
             * **解決できなかった曲の数を出す。** 黙って減るより見えるほうがよい
             * （docs/08 §1.3）。ライブラリを同期し直すと解決することがある。
             */
            if (playlist.missingCount > 0) {
                Text(
                    text = "${playlist.missingCount} 曲がライブラリで見つかりません 再生時は飛ばします",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

        /*
         * **掴んで並べ替える**（docs/adr/0055 の追記）。
         *
         * 掴むのは右端の取っ手だけにする。行そのものを掴めるようにすると、
         * 「押して再生」と競合して**押したつもりが少し動く**が起きる。
         *
         * 行の高さは測らず固定する。`LazyColumn` は画面外の行を持たないので、
         * 測った高さを当てにすると**長い一覧で行き先がずれる**。
         */
        var dragging by remember(playlist.id) { mutableStateOf<Int?>(null) }
        var dragOffset by remember(playlist.id) { mutableStateOf(0f) }

        val rowHeight = ROW_HEIGHT
        val rowHeightPx = with(LocalDensity.current) { rowHeight.toPx() }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            itemsIndexed(playlist.entries) { index, entry ->
                val isDragging = dragging == index
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(rowHeight)
                        // 掴んでいる行だけ前へ出し、指に追従させる。
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer { translationY = if (isDragging) dragOffset else 0f }
                        .background(
                            if (isDragging) {
                                MaterialTheme.colorScheme.surfaceVariant
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                        )
                        .clickable(enabled = entry.isPlayable) {
                            presenter.play(playlist.id, startAt = entry.position)
                        }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = entry.displayTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        // 再生できない行は薄くする。**消さずに見せる。**
                        color = if (entry.isPlayable) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    // 引き当てられなかった行は素性が分からない。**推測で出さない。**
                    if (entry.track?.quality?.isHighResolution == true) HighResBadge()
                    Action("×") { presenter.removeEntry(playlist.id, index) }

                    // 取っ手。ここだけが掴める。
                    Text(
                        text = "≡",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .pointerInput(playlist.id, index, playlist.entries.size) {
                                detectDragGestures(
                                    onDragStart = {
                                        dragging = index
                                        dragOffset = 0f
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragOffset += amount.y
                                    },
                                    onDragEnd = {
                                        val to = DragReorder.targetIndex(
                                            from = index,
                                            offsetPx = dragOffset,
                                            rowHeightPx = rowHeightPx,
                                            count = playlist.entries.size,
                                        )
                                        if (to != index) presenter.move(playlist.id, index, to)
                                        dragging = null
                                        dragOffset = 0f
                                    },
                                    onDragCancel = {
                                        dragging = null
                                        dragOffset = 0f
                                    },
                                )
                            },
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
        }
    }
}

/** 並べ替えの計算に使うので**固定する**（測ると長い一覧でずれる）。 */
private val ROW_HEIGHT = 40.dp

@Composable
private fun Action(label: String, onClick: () -> Unit) {
    /*
     * **押した当人が消えるものが混ざっている**（「×」は自分の行を、
     * 「削除」は自分ごと面を消す）。焦点を持ったまま消えると後で落ちるので、
     * ここで一律に外す（docs/adr/0057）。
     *
     * 呼ぶ側に判断させない。消えるかどうかは押してみるまで分からないし、
     * 後から足したものが漏れる。
     */
    Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .clickable(onClick = rememberSelfRemovingClick(onClick))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}
