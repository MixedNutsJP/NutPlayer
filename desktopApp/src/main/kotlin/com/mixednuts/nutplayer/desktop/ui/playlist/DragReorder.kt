package com.mixednuts.nutplayer.desktop.ui.playlist

import kotlin.math.roundToInt

/**
 * 掴んで動かしたときの行き先（docs/adr/0055 の追記）。
 *
 * **添字の計算を画面から切り離す。** ここが1行ずれるだけで
 * 「1つ下へ動かしたのに動かない」「端で消える」が起きるが、
 * 画面のまま持っていると目で確かめるしかなくなる
 * （[moveItem][com.mixednuts.nutplayer.domain.playlist.moveItem] と同じ考え方）。
 */
object DragReorder {

    /**
     * [from] の行を [offsetPx] だけ動かしたときの行き先。
     *
     * **半分を超えたら隣**。四捨五入にすると、行の高さの半分で入れ替わり、
     * 見た目（掴んだ行が隣の行の中心を越えた）と一致する。
     *
     * 端は詰める。**一覧の外へは出さない**（消えたように見える）。
     */
    fun targetIndex(from: Int, offsetPx: Float, rowHeightPx: Float, count: Int): Int {
        if (count <= 0) return 0
        // 高さが取れていないうちは動かさない。0 で割ると行き先が跳ぶ。
        if (rowHeightPx <= 0f) return from.coerceIn(0, count - 1)

        val moved = from + (offsetPx / rowHeightPx).roundToInt()
        return moved.coerceIn(0, count - 1)
    }
}
