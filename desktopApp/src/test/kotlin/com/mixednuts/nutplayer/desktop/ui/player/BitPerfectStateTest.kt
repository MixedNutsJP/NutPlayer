package com.mixednuts.nutplayer.desktop.ui.player

import com.mixednuts.nutplayer.desktop.audio.BitPerfectObstacle
import com.mixednuts.nutplayer.desktop.audio.BitPerfectVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * ビットパーフェクトのつまみの見え方（docs/adr/0052 決定4 の追記）。
 *
 * **「頼んだこと」と「そうなっていること」を1つの点灯で兼ねない**のが要点。
 * 兼ねていたときは、何も鳴らしていない間ずっと消灯していた。
 */
class BitPerfectStateTest {

    @Test
    fun `切っていれば消灯する`() {
        assertEquals(
            BitPerfectState.OFF,
            BitPerfectState.of(requested = false, verdict = null),
        )
        assertEquals(BadgeTone.OFF, BitPerfectState.OFF.tone)
    }

    @Test
    fun `点けていれば何も鳴らしていなくても消灯しない`() {
        /*
         * **これが直したかったもの。** 判定の材料は再生中にしか無いので、
         * 成立で点灯を兼ねると起動直後は必ず消灯し、切っているように見えた。
         */
        val state = BitPerfectState.of(requested = true, verdict = null)

        assertEquals(BitPerfectState.UNVERIFIED, state)
        assertNotEquals(BadgeTone.OFF, state.tone)
    }

    @Test
    fun `確かめていないうちは成立と言わない`() {
        // 点いてはいるが、`ON` ではない。言い切れないものを言い切らない。
        assertEquals(BadgeTone.UNCERTAIN, BitPerfectState.UNVERIFIED.tone)
    }

    @Test
    fun `成立していれば点灯する`() {
        val state = BitPerfectState.of(
            requested = true,
            verdict = BitPerfectVerdict.Achieved(),
        )

        assertEquals(BitPerfectState.ACHIEVED, state)
        assertEquals(BadgeTone.ON, state.tone)
        assertEquals("Bit P", state.label)
    }

    @Test
    fun `許容して成立した場合も点灯する`() {
        // 共有モードは Windows のリサンプルを許容する（docs/adr/0052 決定7）。
        val state = BitPerfectState.of(
            requested = true,
            verdict = BitPerfectVerdict.Achieved(
                tolerated = listOf(BitPerfectObstacle.RATE_MISMATCH),
            ),
        )

        assertEquals(BadgeTone.ON, state.tone)
    }

    @Test
    fun `成立していなければ疑問符を付ける`() {
        val state = BitPerfectState.of(
            requested = true,
            verdict = BitPerfectVerdict.Blocked(listOf(BitPerfectObstacle.EFFECTS_APPLIED)),
        )

        assertEquals(BitPerfectState.BLOCKED, state)
        assertEquals("Bit P?", state.label)
    }

    @Test
    fun `未確認と不成立を見分けられる`() {
        // どちらも「成立ではない」が、**同じ見え方にしない**。
        val unverified = BitPerfectState.of(requested = true, verdict = null)
        val blocked = BitPerfectState.of(
            requested = true,
            verdict = BitPerfectVerdict.Blocked(listOf(BitPerfectObstacle.ENDPOINT_VOLUME)),
        )

        assertNotEquals(unverified, blocked)
        assertNotEquals(unverified.label, blocked.label)
    }

    @Test
    fun `消灯するのは切っているときだけ`() {
        // **点いていない＝OFF、と読めること。** ここが崩れると誤解が生まれる。
        BitPerfectState.entries.forEach { state ->
            assertEquals(
                "${state.name} の点灯",
                state == BitPerfectState.OFF,
                state.tone == BadgeTone.OFF,
            )
        }
    }
}
