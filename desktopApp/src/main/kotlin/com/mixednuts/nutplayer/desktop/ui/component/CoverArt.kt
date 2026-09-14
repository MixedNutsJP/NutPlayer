package com.mixednuts.nutplayer.desktop.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.desktop.image.Cover
import com.mixednuts.nutplayer.desktop.image.CoverLoader
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.CoverSize

/**
 * ジャケット1枚（docs/adr/0062 決定6）。
 *
 * **無いときも同じ大きさの枠を出す。** 出したり出さなかったりすると、
 * 隣の行の字下げが揃わず、一覧が波打つ。
 *
 * [hasArtwork] が false のアルバムは取りに行かない。404 を叩いてから諦めない。
 */
@Composable
fun CoverArt(
    albumId: AlbumId,
    hasArtwork: Boolean,
    size: Dp,
    loader: CoverLoader,
    modifier: Modifier = Modifier,
    requested: CoverSize = CoverSize.THUMBNAIL,
) {
    /*
     * 取れた画像。**この composable が出ている間だけ意味を持つ**値なので
     * ここに閉じる（docs/06 §1.2）。覚えておくのは [CoverLoader] の仕事。
     */
    var cover by remember(albumId, requested) { mutableStateOf<Cover?>(null) }

    LaunchedEffect(albumId, requested, hasArtwork) {
        cover = if (hasArtwork) loader.load(albumId, requested) else Cover.Missing
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        when (val current = cover) {
            is Cover.Loaded -> Image(
                bitmap = current.image,
                contentDescription = null,
                // 正方形でない画像が来ても枠を溢れさせない。
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
            )

            // 読み込み中も「持っていない」ときも、枠だけが見えている状態にする。
            // **回る印を出さない。** 一覧に何十個も並ぶと画面が騒がしくなる。
            Cover.Missing, null -> Text(
                text = "♪",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
