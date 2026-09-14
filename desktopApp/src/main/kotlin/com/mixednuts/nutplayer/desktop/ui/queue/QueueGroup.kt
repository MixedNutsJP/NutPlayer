package com.mixednuts.nutplayer.desktop.ui.queue

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.Track

/**
 * キューの中の、ひとつづきの同じアルバム（docs/adr/0062 決定3）。
 *
 * キューは「アルバムが数珠つなぎになったもの」なので、区切らずに並べると
 * **どこからどこまでが1枚なのか分からない**平らな一覧になる。
 */
data class QueueGroup(
    val albumId: AlbumId,
    val title: String,
    /** 見出しに出す名前。集約キーの方を使う（→ ADR-0003）。 */
    val artist: String,
    /** 画像を持たないアルバムは**取りに行かない。** 404 を叩いてから諦めない。 */
    val hasArtwork: Boolean,
    val entries: List<Entry>,
) {

    /** キューの1行。[index] は `PlaybackQueue.tracks` の添字。 */
    data class Entry(val index: Int, val track: Track)

    companion object {

        /**
         * [tracks] を**連続する同じアルバムごと**にまとめる。
         *
         * 離れた位置に同じアルバムが出てきたら**別のまとまりにする。**
         * 1つに寄せると、キューの並びと一覧の並びが食い違う。
         * 行を押して飛ぶ先は添字なので、**並びが食い違うと別の曲が鳴る。**
         */
        fun of(tracks: List<Track>): List<QueueGroup> {
            val groups = mutableListOf<QueueGroup>()

            tracks.forEachIndexed { index, track ->
                val entry = Entry(index, track)
                val last = groups.lastOrNull()

                if (last != null && last.albumId == track.albumId) {
                    groups[groups.lastIndex] = last.copy(entries = last.entries + entry)
                } else {
                    groups += QueueGroup(
                        albumId = track.albumId,
                        title = track.albumTitle,
                        artist = track.albumArtist.value,
                        hasArtwork = track.hasArtwork,
                        entries = listOf(entry),
                    )
                }
            }
            return groups
        }
    }
}
