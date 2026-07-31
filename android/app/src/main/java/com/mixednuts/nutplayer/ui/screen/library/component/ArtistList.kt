package com.mixednuts.nutplayer.ui.screen.library.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.domain.model.Artist
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.ui.component.EmptyMessage
import com.mixednuts.nutplayer.ui.component.TwoLineText

@Composable
fun ArtistList(artists: List<Artist>, onArtistClick: (ArtistName) -> Unit) {
    if (artists.isEmpty()) {
        EmptyMessage("アーティストがありません。")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(artists, key = { it.name.value }) { artist ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onArtistClick(artist.name) }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TwoLineText(
                    primary = artist.name.value,
                    // シリーズはフォルダ由来の別軸。ユニット名との違いが分かるよう併記する。
                    secondary = "${artist.series.value} ・ ${artist.albumCount}枚 ・ ${artist.trackCount}曲",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
