package com.mixednuts.nutplayer.playback

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.mixednuts.nutplayer.domain.playback.PlaybackMode
import com.mixednuts.nutplayer.domain.playback.RepeatMode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * `Player.REPEAT_MODE_*` はコンパイル時の Int 定数なので、
 * 端末も Robolectric も無しで写像を固定できる。
 */
@UnstableApi
class PlaybackModeMapperTest {

    private val mapper = PlaybackModeMapper()

    @Test
    fun `リピートの段が Media3 の定数と往復する`() {
        RepeatMode.entries.forEach { repeat ->
            val media3 = mapper.toMedia3(repeat)
            assertEquals(repeat, mapper.toDomain(shuffleEnabled = false, repeatMode = media3).repeat)
        }
    }

    @Test
    fun `Media3 の定数がそれぞれ別の段に写る`() {
        assertEquals(Player.REPEAT_MODE_OFF, mapper.toMedia3(RepeatMode.OFF))
        assertEquals(Player.REPEAT_MODE_ALL, mapper.toMedia3(RepeatMode.ALL))
        assertEquals(Player.REPEAT_MODE_ONE, mapper.toMedia3(RepeatMode.ONE))
    }

    @Test
    fun `すべてのモードが player の値と往復する`() {
        PlaybackMode.entries.forEach { mode ->
            val restored = mapper.toDomain(
                shuffleEnabled = mode.shuffleEnabled,
                repeatMode = mapper.toMedia3(mode.repeat),
            )
            assertEquals(mode, restored)
        }
    }

    @Test
    fun `外部から来る組も表現できる`() {
        // 巡回では作れないが、通知や Bluetooth からは届く。
        assertEquals(
            PlaybackMode.SHUFFLE_REPEAT_ONE,
            mapper.toDomain(shuffleEnabled = true, repeatMode = Player.REPEAT_MODE_ONE),
        )
    }

    @Test
    fun `知らない repeatMode は OFF に落ちる`() {
        // repeatMode は Int なので、Media3 が値を増やしても型では弾けない。
        assertEquals(
            PlaybackMode.SEQUENTIAL,
            mapper.toDomain(shuffleEnabled = false, repeatMode = 99),
        )
        assertEquals(
            PlaybackMode.SHUFFLE,
            mapper.toDomain(shuffleEnabled = true, repeatMode = -1),
        )
    }
}
