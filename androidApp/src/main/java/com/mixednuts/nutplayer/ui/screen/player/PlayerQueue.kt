package com.mixednuts.nutplayer.ui.screen.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.domain.model.PlaybackQueue
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.playback.QueueGroup
import com.mixednuts.nutplayer.domain.playback.QueueRow
import com.mixednuts.nutplayer.ui.component.Artwork
import com.mixednuts.nutplayer.ui.component.HighResBadge

/**
 * 再生画面のキュー（docs/adr/0067 決定1）。
 *
 * **ジャケットと曲情報があった場所に出る。** 縦に積み足すと、低い画面
 * （[com.mixednuts.nutplayer.ui.ScreenHeightClass.COMPACT]）でレイアウトが先に壊れる。
 *
 * 並べ方は Windows と同じ規則（[QueueGroup] / [QueueRow] は `shared`）。
 * **同じものを2度考えない**（docs/adr/0067 決定5）。
 */
@Composable
fun PlayerQueue(
    queue: PlaybackQueue,
    playingId: TrackId?,
    coverUrlOf: (QueueGroup) -> String?,
    onPlayIndex: (Int) -> Unit,
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier,
) {
    // 並びが変わらない限り組み直さない。曲が変わるたびに全行を作り直さない。
    val rows = remember(queue.tracks) { QueueRow.of(QueueGroup.of(queue.tracks)) }

    /*
     * 開いたときに、いま鳴っている曲まで寄せる。
     *
     * **曲が変わるたびには追わない。** 眺めている最中に勝手に飛ぶと、
     * 読んでいた場所を見失う。
     */
    LaunchedEffect(Unit) {
        listState.scrollToItem(QueueRow.positionOf(rows, queue.currentIndex))
    }

    LazyColumn(state = listState, modifier = modifier.fillMaxSize()) {
        items(rows, key = ::rowKeyOf) { row ->
            when (row) {
                is QueueRow.Header -> GroupHeader(row.group, coverUrlOf)
                is QueueRow.Song -> SongRow(
                    row = row,
                    isPlaying = row.entry.track.id == playingId,
                    onClick = { onPlayIndex(row.entry.index) },
                )
            }
        }
    }
}

/**
 * 一覧の鍵。
 *
 * **同じアルバムがキューに2度出ることがある**ので、見出しの鍵に albumId を使わない。
 * 曲は添字が一意なので、それをそのまま使う。
 */
private fun rowKeyOf(row: QueueRow): String = when (row) {
    is QueueRow.Header -> "h:${row.group.entries.firstOrNull()?.index ?: -1}"
    is QueueRow.Song -> "s:${row.entry.index}"
}

@Composable
private fun GroupHeader(group: QueueGroup, coverUrlOf: (QueueGroup) -> String?) {
    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Artwork(
            url = coverUrlOf(group),
            contentDescription = group.title,
            modifier = Modifier.size(40.dp),
        )
        Column {
            Text(
                text = group.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = group.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 曲1行。**1タップでその曲へ飛ぶ**（docs/adr/0062 決定5）。
 *
 * 一覧の他の場所も1タップで鳴るので、ここだけ二度押させない。
 */
@Composable
private fun SongRow(row: QueueRow.Song, isPlaying: Boolean, onClick: () -> Unit) {
    val track = row.entry.track

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (isPlaying) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.surface
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "${row.number}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.width(24.dp),
        )
        Text(
            text = track.title,
            style = MaterialTheme.typography.bodyLarge,
            // 鳴っている行だけ色を変える。**並びは動かさない**ので、
            // どこを鳴らしているかはこの色でしか分からない。
            color = if (isPlaying) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (track.quality.isHighResolution) HighResBadge()
        Text(
            text = formatDuration(track.durationSeconds),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatDuration(seconds: Double): String {
    val total = seconds.toLong()
    return "%d:%02d".format(total / 60, total % 60)
}
