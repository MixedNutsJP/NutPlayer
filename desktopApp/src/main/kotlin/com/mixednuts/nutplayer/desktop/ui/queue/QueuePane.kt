package com.mixednuts.nutplayer.desktop.ui.queue

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.desktop.image.CoverLoader
import com.mixednuts.nutplayer.desktop.ui.component.CoverArt
import com.mixednuts.nutplayer.desktop.ui.component.HighResBadge
import com.mixednuts.nutplayer.desktop.ui.component.TrackText
import com.mixednuts.nutplayer.domain.model.CoverSize
import com.mixednuts.nutplayer.domain.playback.QueueGroup
import com.mixednuts.nutplayer.domain.playback.QueueRow
import com.mixednuts.nutplayer.domain.model.PlaybackQueue
import com.mixednuts.nutplayer.domain.model.TrackId

/**
 * いま載っているキュー（docs/adr/0062）。
 *
 * **横へ列を足さず、下に敷く**（決定1）。フォルダの列は既に横スクロールしており、
 * 4列目を足すと曲を探すのに横へ流すことになる。
 *
 * 並びは**キューの順そのまま**で、シャッフル中も並べ替えない（決定4）。
 * この面の役目は次を予告することではなく、**載っている曲から選ぶこと。**
 */
@Composable
fun QueuePane(
    queue: PlaybackQueue,
    playingId: TrackId?,
    covers: CoverLoader,
    onPlayIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (queue.tracks.isEmpty()) {
        Box(modifier = modifier.background(MaterialTheme.colorScheme.background)) {
            Text(
                text = "キューは空です 一覧から再生を始めてください",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        return
    }

    // 並びが変わらない限り組み直さない。曲が変わるたびに 80 行を作り直さない。
    val rows = remember(queue.tracks) { QueueRow.of(QueueGroup.of(queue.tracks)) }

    Row(modifier = modifier.background(MaterialTheme.colorScheme.background)) {
        NowPlaying(
            queue = queue,
            covers = covers,
            modifier = Modifier.width(NOW_PLAYING_WIDTH).fillMaxHeight(),
        )
        VerticalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        QueueList(
            rows = rows,
            currentIndex = queue.currentIndex,
            playingId = playingId,
            covers = covers,
            onPlayIndex = onPlayIndex,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
    }
}

/**
 * 面の左。**いま鳴っている曲**のジャケットと名前。
 *
 * 再生バーにも曲名は出ているが、あちらは1行に詰めて省略が入る。
 * ここは幅があるので、アルバムまで出す。
 */
@Composable
private fun NowPlaying(queue: PlaybackQueue, covers: CoverLoader, modifier: Modifier = Modifier) {
    val track = queue.current

    BoxWithConstraints(modifier = modifier.padding(16.dp)) {
        /*
         * **ジャケットは残りの高さに合わせる。** 面の高さは仕切りで変わるので、
         * 決め打ちにすると低くしたときに曲名が下から切れる（2026-09-14 の目視で判明）。
         */
        val coverSize = minOf(maxWidth, maxHeight - TEXT_BLOCK_HEIGHT).coerceAtLeast(0.dp)

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (track != null) {
                CoverArt(
                    albumId = track.albumId,
                    hasArtwork = track.hasArtwork,
                    size = coverSize,
                    loader = covers,
                    // 大きく出すのでサムネイルでは粗い（docs/04-api-design.md §5）。
                    requested = CoverSize.FULL,
                )
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.albumTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "${queue.currentIndex + 1} / ${queue.tracks.size} 曲",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun QueueList(
    rows: List<QueueRow>,
    currentIndex: Int,
    playingId: TrackId?,
    covers: CoverLoader,
    onPlayIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()

    /*
     * 開いたときに、いま鳴っている曲まで寄せる。
     *
     * **曲が変わるたびには追わない。** 面を開いたまま一覧を眺めている最中に
     * 勝手に飛ぶと、読んでいた場所を見失う。
     */
    LaunchedEffect(Unit) {
        listState.scrollToItem(QueueRow.positionOf(rows, currentIndex))
    }

    LazyColumn(state = listState, modifier = modifier.fillMaxSize()) {
        items(rows, key = ::rowKeyOf) { row ->
            when (row) {
                is QueueRow.Header -> GroupHeader(group = row.group, covers = covers)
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
private fun GroupHeader(group: QueueGroup, covers: CoverLoader) {
    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CoverArt(
            albumId = group.albumId,
            hasArtwork = group.hasArtwork,
            size = THUMBNAIL_SIZE,
            loader = covers,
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
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 曲1行。**1クリックでそこへ飛ぶ**（docs/adr/0062 決定5）。
 *
 * フォルダの列の曲行が1クリックなので、同じ一覧で作法を変えない。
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
                    MaterialTheme.colorScheme.background
                },
            )
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 16.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "${row.number}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.width(NUMBER_WIDTH),
        )
        Text(
            text = track.title,
            style = MaterialTheme.typography.bodyMedium,
            // 鳴っている行だけ色を変える。**並びは動かさない**（決定4）ので、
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
            text = TrackText.quality(track.quality),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.width(FORMAT_WIDTH),
        )
        Text(
            text = TrackText.duration(track.durationSeconds),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** 左の「いま鳴っている曲」の幅。ジャケットと曲名が収まる最小限。 */
private val NOW_PLAYING_WIDTH = 200.dp

/** 曲名（2行）・アルバム・曲数に要る高さ。**ジャケットはこれを引いた残り。** */
private val TEXT_BLOCK_HEIGHT = 92.dp

private val THUMBNAIL_SIZE = 36.dp

/** 曲番の桁。3桁まで揃う幅を取る。 */
private val NUMBER_WIDTH = 24.dp

/** `FLAC 44.1kHz 16bit` が切れない幅。 */
private val FORMAT_WIDTH = 128.dp
