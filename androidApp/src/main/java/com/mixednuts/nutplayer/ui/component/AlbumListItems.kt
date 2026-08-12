package com.mixednuts.nutplayer.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumId

/**
 * アルバム行。ライブラリ / シリーズ詳細 / アーティスト詳細の3画面で使う。
 *
 * Composable ではなく [LazyListScope] の拡張にしてあるのは、
 * **各画面が自分の LazyColumn を持てるようにする**ため。
 * シリーズ詳細はこの前にアーティストのチップ行をヘッダとして差し込む。
 */
fun LazyListScope.albumItems(
    albums: List<Album>,
    coverUrlOf: (Album) -> String?,
    onAlbumClick: (AlbumId) -> Unit,
) {
    items(albums, key = { it.id.value }) { album ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onAlbumClick(album.id) }
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Artwork(
                url = coverUrlOf(album),
                contentDescription = album.title,
                modifier = Modifier.size(56.dp),
            )
            TwoLineText(
                primary = album.title,
                secondary = "${album.albumArtist.value} ・ ${album.trackCount}曲",
                modifier = Modifier.weight(1f),
            )
            if (album.isHighResolution) {
                HighResBadge()
            }
        }
    }
}
