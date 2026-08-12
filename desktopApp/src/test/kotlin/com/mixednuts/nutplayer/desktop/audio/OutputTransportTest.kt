package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.audio.AudioOutputMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 経路と BP の入切を分けて扱う（docs/adr/0052）。
 *
 * **どちらかを触ったときに、もう片方が巻き添えで変わらないこと**が要点。
 */
class OutputTransportTest {

    @Test
    fun `経路を切り替えてもBPの入切は持ち越す`() {
        assertEquals(
            AudioOutputMode.ExclusiveBitPerfect,
            OutputTransport.toggleTransport(AudioOutputMode.SharedBitPerfect),
        )
        assertEquals(
            AudioOutputMode.SharedBitPerfect,
            OutputTransport.toggleTransport(AudioOutputMode.ExclusiveBitPerfect),
        )
    }

    @Test
    fun `BPを切ったまま排他へ移ると排他BPになる`() {
        /*
         * **排他に「BP 切」は無い。** 機器を占有して要求どおりの形式でしか
         * 開かない以上、そこへ加工を挟む意味が無い。
         */
        assertEquals(
            AudioOutputMode.ExclusiveBitPerfect,
            OutputTransport.toggleTransport(AudioOutputMode.Shared),
        )
    }

    @Test
    fun `BPを切り替えても経路は持ち越す`() {
        assertEquals(
            AudioOutputMode.SharedBitPerfect,
            OutputTransport.toggleBitPerfect(AudioOutputMode.Shared),
        )
        assertEquals(
            AudioOutputMode.Shared,
            OutputTransport.toggleBitPerfect(AudioOutputMode.SharedBitPerfect),
        )
    }

    @Test
    fun `排他ではBPを切れない`() {
        assertEquals(
            AudioOutputMode.ExclusiveBitPerfect,
            OutputTransport.toggleBitPerfect(AudioOutputMode.ExclusiveBitPerfect),
        )
        assertFalse(OutputTransport.EXCLUSIVE.canToggleBitPerfect)
        assertTrue(OutputTransport.SHARED.canToggleBitPerfect)
    }

    @Test
    fun `すべての出力モードが経路へ写る`() {
        // **enum が増えたら落ちること**が狙い。画面の分岐が漏れる前に気づける。
        AudioOutputMode.entries.forEach { mode ->
            assertEquals(mode, OutputTransport.of(mode).modeFor(mode.isBitPerfect))
        }
    }
}
