package com.mixednuts.nutplayer.desktop.image

import androidx.compose.ui.graphics.ImageBitmap

/**
 * ジャケットの取得結果（docs/adr/0062 決定6）。
 *
 * `ImageBitmap?` にしない。**null が「まだ取っていない」と「持っていない」の
 * どちらにも読める**ため、取れなかったアルバムを毎回取りに行くことになる。
 */
sealed interface Cover {

    data class Loaded(val image: ImageBitmap) : Cover

    /** 画像を持たないアルバム、または取れなかったもの。**覚えて二度と取りに行かない。** */
    data object Missing : Cover
}
