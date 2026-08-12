package com.mixednuts.nutplayer.ui.screen.library.component

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.ui.component.EmptyMessage
import com.mixednuts.nutplayer.ui.component.albumItems

@Composable
fun AlbumList(
    albums: List<Album>,
    coverUrlOf: (Album) -> String?,
    onAlbumClick: (AlbumId) -> Unit,
) {
    if (albums.isEmpty()) {
        EmptyMessage("アルバムがありません。")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        albumItems(albums, coverUrlOf, onAlbumClick)
    }
}
