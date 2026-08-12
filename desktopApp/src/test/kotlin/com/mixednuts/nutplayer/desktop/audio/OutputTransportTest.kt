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
    fun `経路を選び直してもBPの入切は持ち越す`() {
        // **経路を選び直しただけで音が変わらない**こと。画面は二択を並べて出す。
        assertEquals(
            AudioOutputMode.ExclusiveBitPerfect,
            OutputTransport.EXCLUSIVE.modeFor(AudioOutputMode.SharedBitPerfect.isBitPerfect),
        )
        assertEquals(
            AudioOutputMode.SharedBitPerfect,
            OutputTransport.SHARED.modeFor(AudioOutputMode.ExclusiveBitPerfect.isBitPerfect),
        )
        assertEquals(
            AudioOutputMode.Shared,
            OutputTransport.SHARED.modeFor(AudioOutputMode.Shared.isBitPerfect),
        )
    }

    @Test
    fun `BPを切ったまま排他を選ぶと排他BPになる`() {
        /*
         * **排他に「BP 切」は無い。** 機器を占有して要求どおりの形式でしか
         * 開かない以上、そこへ加工を挟む意味が無い。
         */
        assertEquals(
            AudioOutputMode.ExclusiveBitPerfect,
            OutputTransport.EXCLUSIVE.modeFor(AudioOutputMode.Shared.isBitPerfect),
        )
    }

    @Test
    fun `どの出力モードでも経路の点灯は必ず片方だけ`() {
        /*
         * **二択なのに両方消灯（あるいは両方点灯）にしない。**
         * 実際に「共有を選んでいるのに共有が消灯」という状態を作ってしまった。
         */
        AudioOutputMode.entries.forEach { mode ->
            val lit = OutputTransport.entries.filter { it == OutputTransport.of(mode) }
            assertEquals(1, lit.size)
        }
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
