package com.mixednuts.nutplayer.domain.playback

import kotlin.random.Random

/**
 * 再生順の組み立て（docs/adr/0019・0063・0068）。
 *
 * 返すのは**キューの添字を並べた列**で、曲そのものではない。
 * 並び（`PlaybackQueue.tracks`）は動かさず、**どの順で鳴らすかだけ**をここが決める
 * （→ ADR-0062 決定4）。
 *
 * **Windows と Android の両方が使う**（→ ADR-0068 決定2）。
 * Windows は `DesktopPlayer` が、Android は `ShuffleOrderKeeper` が
 * ここで作った列を再生エンジンへ渡す。
 * **規則を2度書かない。** 特に「新しい周の先頭に直前の曲を置かない」が片方だけ欠けると、
 * **片方の端末でだけ同じ曲が続く**という追いにくい差になる。
 *
 * 再生エンジンから切り出してあるのは**端末も音も無しで確かめるため。**
 */
class PlaybackOrder(private val random: Random) {

    /**
     * [startIndex] から始まる順を作る。
     *
     * シャッフルでも**開始曲は先頭に固定する**。選んだ曲以外から鳴り出すと、
     * 「この曲を選んだ」という操作の結果に見えない。
     */
    fun startingAt(size: Int, startIndex: Int, shuffled: Boolean): List<Int> =
        if (!shuffled) {
            List(size) { it }.let { it.drop(startIndex) + it.take(startIndex) }
        } else {
            listOf(startIndex) + (0 until size).filter { it != startIndex }.shuffled(random)
        }

    /**
     * 次の周の順を作る（docs/adr/0063 決定3）。
     *
     * [avoidFirst] を先頭に置かない。**直前に鳴った曲がまた先頭に来ると、
     * 一周したことが分からないどころか故障に見える**（22 曲なら 1/22 で起きる）。
     *
     * 曲が1つしかなければ避けようが無いので、そのまま返す。
     */
    fun nextPass(size: Int, avoidFirst: Int): List<Int> {
        val shuffled = (0 until size).shuffled(random)
        if (size <= 1 || shuffled.firstOrNull() != avoidFirst) return shuffled

        /*
         * **混ぜ直さない。** 「先頭が当たりでなくなるまで引き直す」と、
         * 引き直しの回数だけ他の位置の分布が歪む。後ろの1つと入れ替えるだけで済む。
         */
        val swapAt = 1 + random.nextInt(size - 1)
        return shuffled.toMutableList().also {
            it[0] = it[swapAt]
            it[swapAt] = avoidFirst
        }
    }
}
