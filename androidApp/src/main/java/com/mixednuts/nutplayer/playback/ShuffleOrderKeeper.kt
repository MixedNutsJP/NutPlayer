package com.mixednuts.nutplayer.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import com.mixednuts.nutplayer.domain.playback.PlaybackOrder
import kotlin.random.Random

/**
 * シャッフルの順を持ち、**一周ごとに作り直す**（docs/adr/0068）。
 *
 * ## なぜ順をこちらで作るのか
 *
 * ExoPlayer が自分で作った順は**外から読めない**ので、
 * 「いまが最後の曲か」が分からない。こちらで作って渡せば、こちらが知っている。
 *
 * ## なぜサービスの中に居るのか
 *
 * 並びを差し替える `setShuffleOrder` は `ExoPlayer` のもので、
 * 画面側が持つ `MediaController` には無い（docs/adr/0068 背景）。
 * **画面へ口を足さず、プレイヤーの持ち主の隣に置く**（決定4）。
 *
 * ## 次の周をいつ決めるか
 *
 * **最後の曲へ移った時点**（決定3）。ExoPlayer は次の曲を先に読み込むので、
 * 一周した瞬間に決めるのでは間に合わない。
 *
 * 渡す順は**いまの曲を先頭に置いた列**にする。ExoPlayer は
 * 「新しい順の中でいまの曲が居る位置」の次を次曲とするため、
 * 先頭に置かないと**その次に何が来るかをこちらが決められない。**
 */
@UnstableApi
class ShuffleOrderKeeper(
    private val player: ExoPlayer,
    private val random: Random,
) : Player.Listener {

    private val orders = PlaybackOrder(random)

    /** いま渡してある順。**空なら何も渡していない。** */
    private val installed = mutableListOf<Int>()

    /**
     * 曲が入れ替わった。**前の順は当てにならない。**
     *
     * ただし [ExoPlayer.setShuffleOrder] 自身もここへ来る。
     * 素直に作り直すと**自分の変更で自分がまた作り直す**ことになり、
     * 1回の操作で何度も引き直していた（2026-09-14 に実機のログで判明）。
     *
     * **曲数が変わっていなければ触らない。** 同じ曲数の別のキューに入れ替わった場合も
     * 触らないが、順はもともと無作為なので実害が無い。
     */
    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
        if (player.mediaItemCount == installed.size) return
        install()
    }

    /** シャッフルを入れた時点で作る。**切ったときは使われないので触らない。** */
    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        if (shuffleModeEnabled) install()
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (!player.shuffleModeEnabled) return
        // 一周しないモードでは組み直す機会が無い（docs/adr/0068 決定5）。
        if (player.repeatMode != Player.REPEAT_MODE_ALL) return
        if (installed.size <= 1) return

        // 最後の曲へ移ったときだけ。**ここで次の周が決まる。**
        if (player.currentMediaItemIndex != installed.last()) return
        install()
    }

    /**
     * いまの曲を先頭にした順を作って渡す。
     *
     * 種は毎回引き直す。`DefaultShuffleOrder` はキューへの追加・削除で
     * 順を作り直すときにこれを使う。
     */
    private fun install() {
        val count = player.mediaItemCount
        val current = player.currentMediaItemIndex

        installed.clear()
        if (count <= 1 || current !in 0 until count) return

        val next = orders.startingAt(size = count, startIndex = current, shuffled = true)
        installed.addAll(next)
        player.setShuffleOrder(DefaultShuffleOrder(next.toIntArray(), random.nextLong()))
    }
}
