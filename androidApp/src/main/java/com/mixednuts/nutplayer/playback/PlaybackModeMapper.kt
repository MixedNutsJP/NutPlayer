package com.mixednuts.nutplayer.playback

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.mixednuts.nutplayer.domain.playback.PlaybackMode
import com.mixednuts.nutplayer.domain.playback.RepeatMode
import javax.inject.Inject

/**
 * domain の [RepeatMode] と Media3 の `Player.REPEAT_MODE_*` を写す。
 *
 * 写像を [PlaybackConnection] に直接書かないのは、そこが `MediaController` を要する
 * **テスト不能な領域**だから。`Player.REPEAT_MODE_*` はコンパイル時の Int 定数なので、
 * このクラスは端末なしのユニットテストで固定できる
 * （`RouteArgumentCodec` に `android.net.Uri` ではなく `java.util.Base64` を選んだのと同じ理由。
 * docs/adr/0010）。
 */
@UnstableApi
class PlaybackModeMapper @Inject constructor() {

    fun toMedia3(repeat: RepeatMode): Int = when (repeat) {
        RepeatMode.OFF -> Player.REPEAT_MODE_OFF
        RepeatMode.ALL -> Player.REPEAT_MODE_ALL
        RepeatMode.ONE -> Player.REPEAT_MODE_ONE
    }

    /**
     * player の実値を写す。
     *
     * `repeatMode` は Int なので、Media3 が将来値を増やしても型では弾けない。
     * 知らない値は OFF に落とす。**[PlaybackMode.of] 側は6値あるので全域**で、
     * ここで落とす必要があるのはリピートの段だけ。
     */
    fun toDomain(shuffleEnabled: Boolean, repeatMode: Int): PlaybackMode = PlaybackMode.of(
        shuffleEnabled = shuffleEnabled,
        repeat = when (repeatMode) {
            Player.REPEAT_MODE_ONE -> RepeatMode.ONE
            Player.REPEAT_MODE_ALL -> RepeatMode.ALL
            else -> RepeatMode.OFF
        },
    )
}
