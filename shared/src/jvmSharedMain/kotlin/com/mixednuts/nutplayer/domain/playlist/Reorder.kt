package com.mixednuts.nutplayer.domain.playlist

/**
 * 並べ替えの添字計算。**純粋関数として切り出してテストする**
 * （docs/08-playlist-and-m3u.md §1.2）。
 *
 * ドラッグ&ドロップの見た目に対応させるのが要点で、
 * `from` の要素を取り除いてから `to` の位置に差し込む。
 * 「取り除いた後の添字」で考えると、後方へ動かすときに1つずれる罠がある。
 * ここに閉じ込めておけば、UI と DAO の両方が同じ規則で動く。
 */
fun <T> moveItem(items: List<T>, from: Int, to: Int): List<T> {
    if (from == to) return items
    if (from !in items.indices) return items

    val target = to.coerceIn(items.indices)
    val moving = items[from]
    val without = items.filterIndexed { index, _ -> index != from }
    return without.subList(0, target) + moving + without.subList(target, without.size)
}
