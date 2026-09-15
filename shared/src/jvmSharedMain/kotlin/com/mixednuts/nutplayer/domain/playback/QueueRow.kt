package com.mixednuts.nutplayer.domain.playback

/**
 * キューの面に上から並ぶもの（docs/adr/0062 決定3）。
 *
 * **Windows と Android の両方が使う**（docs/adr/0067 決定5）。
 *
 * まとまりと曲を**1本の列にしてから**描く。入れ子のまま描くと
 * 「いま鳴っている曲が上から何番目の行か」が数えられず、
 * 面を開いたときにそこへ寄せられない（[positionOf]）。
 */
sealed interface QueueRow {

    /** アルバムの区切り。ジャケットはここに1枚だけ出す。 */
    data class Header(val group: QueueGroup) : QueueRow

    /**
     * 曲1行。
     *
     * [number] は見出しに出す番号。タグの曲番があればそれを、
     * 無ければ**まとまりの中での位置**を使う。
     */
    data class Song(val entry: QueueGroup.Entry, val number: Int) : QueueRow

    companion object {

        fun of(groups: List<QueueGroup>): List<QueueRow> = groups.flatMap { group ->
            listOf(Header(group)) + group.entries.mapIndexed { position, entry ->
                Song(entry, entry.track.trackNumber ?: (position + 1))
            }
        }

        /**
         * キューの [index] 曲目が、上から何番目の行か。**見つからなければ 0。**
         *
         * 曲が1つも無い、あるいはキューが差し替わった直後に呼ばれうる。
         * 例外にすると、面を開いた瞬間に落ちる。
         */
        fun positionOf(rows: List<QueueRow>, index: Int): Int =
            rows.indexOfFirst { it is Song && it.entry.index == index }.coerceAtLeast(0)
    }
}
