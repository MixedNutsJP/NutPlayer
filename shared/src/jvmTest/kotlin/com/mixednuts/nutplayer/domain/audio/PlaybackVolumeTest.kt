package com.mixednuts.nutplayer.domain.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [PlaybackVolume] の検証（docs/adr/0048）。
 *
 * 見たいのは2つ。**範囲の外を作れないこと**と、
 * **ビットパーフェクトでは必ず原音そのままになること**（docs/adr/0035 決定2）。
 */
class PlaybackVolumeTest {

    @Test
    fun `範囲の外は丸める`() {
        assertEquals(PlaybackVolume.Full, PlaybackVolume.of(1.5f))
        assertEquals(PlaybackVolume.Muted, PlaybackVolume.of(-0.2f))
        assertEquals(0.5f, PlaybackVolume.of(0.5f).value, 0f)
    }

    /** つまみの計算が壊れたときに落ちるより、原音そのままへ倒す方が安全。 */
    @Test
    fun `NaN は原音そのままにする`() {
        assertEquals(PlaybackVolume.Full, PlaybackVolume.of(Float.NaN))
    }

    @Test
    fun `無音かどうかが分かる`() {
        assertTrue(PlaybackVolume.Muted.isMuted)
        assertFalse(PlaybackVolume.of(0.01f).isMuted)
        assertFalse(PlaybackVolume.Full.isMuted)
    }

    @Test
    fun `百分率で出せる`() {
        assertEquals(100, PlaybackVolume.Full.percent)
        assertEquals(0, PlaybackVolume.Muted.percent)
        assertEquals(42, PlaybackVolume.of(0.42f).percent)
    }

    /**
     * **標本に係数を掛けた時点でビットパーフェクトではない。**
     * EQ を強制 OFF にするのと同じ理由（docs/adr/0035 決定2）。
     */
    @Test
    fun `ビットパーフェクトでは原音そのままへ落ちる`() {
        val half = PlaybackVolume.of(0.5f)

        assertEquals(PlaybackVolume.Full, half.forOutputMode(AudioOutputMode.SharedBitPerfect))
        assertEquals(PlaybackVolume.Full, half.forOutputMode(AudioOutputMode.ExclusiveBitPerfect))
    }

    @Test
    fun `共有モードではそのまま通る`() {
        val half = PlaybackVolume.of(0.5f)

        assertEquals(half, half.forOutputMode(AudioOutputMode.Shared))
    }

    /** 無音も例外にしない。BP では**無音の指定すら通さない**。 */
    @Test
    fun `ビットパーフェクトでは無音の指定も通らない`() {
        assertEquals(
            PlaybackVolume.Full,
            PlaybackVolume.Muted.forOutputMode(AudioOutputMode.ExclusiveBitPerfect),
        )
    }

    /** すべてのモードで、BP かどうかだけで決まること。 */
    @Test
    fun `落とすかどうかは BP かどうかだけで決まる`() {
        val half = PlaybackVolume.of(0.5f)

        AudioOutputMode.entries.forEach { mode ->
            val expected = if (mode.isBitPerfect) PlaybackVolume.Full else half
            assertEquals("mode=$mode", expected, half.forOutputMode(mode))
        }
    }
}
