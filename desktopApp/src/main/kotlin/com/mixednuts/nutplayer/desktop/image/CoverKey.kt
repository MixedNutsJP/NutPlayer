package com.mixednuts.nutplayer.desktop.image

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.CoverSize

/**
 * ジャケット1枚を指す鍵。
 *
 * **大きさを含める。** 同じアルバムでも一覧向けの 128 と面向けの 512 は別物で、
 * 混ぜると小さい方を引き伸ばして出すことになる。
 */
data class CoverKey(val albumId: AlbumId, val size: CoverSize)
