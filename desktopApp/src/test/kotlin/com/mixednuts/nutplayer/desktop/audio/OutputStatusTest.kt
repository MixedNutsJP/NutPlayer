package com.mixednuts.nutplayer.desktop.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ビットパーフェクトの判定（docs/adr/0052）。
 *
 * **「開けた」と「成立した」を混同しないこと**がこの型の存在理由なので、
 * 成立しない側を厚く確かめる。共有モードは関門が4つあり、
 * どれか1つでも欠ければ成立しない。
 */
class OutputStatusTest {

    @Test
    fun `排他でレートも量子化ビット数も合えば成立する`() {
        val status = exclusive(nativeRate = 96_000, nativeBits = 24)

        assertEquals(BitPerfectVerdict.Achieved(), status.verdictFor(96_000, 24))
    }

    @Test
    fun `排他でも要求と違うレートで開いていれば成立しない`() {
        // miniaudio 経由で実際に起きていた（docs/adr/0049 の実測。TOPPING は常に 192kHz）。
        val status = exclusive(nativeRate = 192_000, nativeBits = 24)

        assertEquals(
            BitPerfectVerdict.Blocked(listOf(BitPerfectObstacle.RATE_MISMATCH)),
            status.verdictFor(96_000, 24),
        )
    }

    @Test
    fun `機器が16bitなら24bitの音源は削られる`() {
        val status = exclusive(nativeRate = 44_100, nativeBits = 16)

        assertEquals(
            BitPerfectVerdict.Blocked(listOf(BitPerfectObstacle.BIT_DEPTH_TRUNCATED)),
            status.verdictFor(44_100, 24),
        )
    }

    @Test
    fun `音源の量子化ビット数が分からなければそこは問わない`() {
        val status = exclusive(nativeRate = 44_100, nativeBits = 16)

        assertEquals(BitPerfectVerdict.Achieved(), status.verdictFor(44_100, sourceBitDepth = null))
    }

    @Test
    fun `共有でRAWが通りレートも合い主音量が満なら成立する`() {
        val status = shared(nativeRate = 44_100, isRaw = true, converting = false, volume = 1.0f)

        assertEquals(BitPerfectVerdict.Achieved(), status.verdictFor(44_100, 24))
    }

    @Test
    fun `共有ではWindowsのリサンプルを許容して成立させる`() {
        /*
         * **共有を選ぶ人は同居を優先している**（docs/adr/0052 決定7）。
         * リサンプルまで拒むと成立する場面が無くなる。TuneBrowser も同じ立場。
         * ただし**許容したことは握り潰さず** tolerated に残す。
         */
        val status = shared(nativeRate = 192_000, isRaw = true, converting = true, volume = 1.0f)

        assertEquals(
            BitPerfectVerdict.Achieved(
                tolerated = listOf(
                    BitPerfectObstacle.RATE_MISMATCH,
                    BitPerfectObstacle.ENGINE_CONVERTING,
                ),
            ),
            status.verdictFor(44_100, 24),
        )
    }

    @Test
    fun `排他ではリサンプルを許容しない`() {
        // 排他を選ぶ人は機器へ届く標本が一致することを求めている。
        val status = exclusive(nativeRate = 192_000, nativeBits = 24)

        assertEquals(
            BitPerfectVerdict.Blocked(listOf(BitPerfectObstacle.RATE_MISMATCH)),
            status.verdictFor(44_100, 24),
        )
    }

    @Test
    fun `共有でも情報が落ちるビット数の変更は許容しない`() {
        // 拡張（16→32）は無損失だが、削る方向は戻らない。
        val status = shared(nativeRate = 44_100, isRaw = true, converting = false, volume = 1.0f)
            .copy(nativeBitDepth = 16)

        assertEquals(
            BitPerfectVerdict.Blocked(listOf(BitPerfectObstacle.BIT_DEPTH_TRUNCATED)),
            status.verdictFor(44_100, 24),
        )
    }

    @Test
    fun `共有でRAWが通らなければ成立しない`() {
        // レートが合っていても APO が乗っていれば標本は変わる。
        val status = shared(nativeRate = 44_100, isRaw = false, converting = false, volume = 1.0f)

        assertEquals(
            BitPerfectVerdict.Blocked(listOf(BitPerfectObstacle.EFFECTS_APPLIED)),
            status.verdictFor(44_100, 24),
        )
    }

    @Test
    fun `共有で機器の音量が下がっていれば成立しない`() {
        val status = shared(nativeRate = 44_100, isRaw = true, converting = false, volume = 0.5f)

        assertEquals(
            BitPerfectVerdict.Blocked(listOf(BitPerfectObstacle.ENDPOINT_VOLUME)),
            status.verdictFor(44_100, 24),
        )
    }

    @Test
    fun `排他では機器の音量もAPOも関門にならない`() {
        /*
         * **排他はエンジンを通らない。** 主音量も APO も標本に触れないので、
         * 共有と同じ基準で弾くと「直しようのない不成立」を出してしまう。
         */
        val status = exclusive(nativeRate = 44_100, nativeBits = 24)
            .copy(isRaw = false, endpointVolume = 0.3f)

        assertEquals(BitPerfectVerdict.Achieved(), status.verdictFor(44_100, 24))
    }

    @Test
    fun `重なった理由はすべて挙げる`() {
        // **1つ直せば済むとは限らない。** 先頭だけ出すと直した後にまた別のが出る。
        val status = shared(nativeRate = 48_000, isRaw = false, converting = true, volume = 0.5f)

        val verdict = status.verdictFor(44_100, 24)

        // 共有なのでリサンプルは許容し、**直せるものだけ**を理由に挙げる。
        assertEquals(
            BitPerfectVerdict.Blocked(
                listOf(
                    BitPerfectObstacle.EFFECTS_APPLIED,
                    BitPerfectObstacle.ENDPOINT_VOLUME,
                ),
            ),
            verdict,
        )
    }

    @Test
    fun `主音量が読めなければ音量では弾かない`() {
        // **分からないことを不成立の根拠にしない。** 読めない環境で常に不成立になる。
        val status = shared(nativeRate = 44_100, isRaw = true, converting = false, volume = null)

        assertEquals(BitPerfectVerdict.Achieved(), status.verdictFor(44_100, 24))
    }

    @Test
    fun `成立しないなら理由が必ずある`() {
        val verdict = shared(nativeRate = 48_000, isRaw = false, converting = false, volume = 1.0f)
            .verdictFor(44_100, 24)

        assertTrue((verdict as BitPerfectVerdict.Blocked).obstacles.isNotEmpty())
    }

    private fun exclusive(nativeRate: Int, nativeBits: Int) = OutputStatus(
        deviceName = "TOPPING USB DAC",
        isExclusive = true,
        streamSampleRateHz = 96_000,
        nativeSampleRateHz = nativeRate,
        nativeBitDepth = nativeBits,
        isRaw = true,
        isEngineConverting = false,
        endpointVolume = null,
    )

    private fun shared(nativeRate: Int, isRaw: Boolean, converting: Boolean, volume: Float?) =
        OutputStatus(
            deviceName = "TOPPING USB DAC",
            isExclusive = false,
            streamSampleRateHz = 44_100,
            nativeSampleRateHz = nativeRate,
            nativeBitDepth = 32,
            isRaw = isRaw,
            isEngineConverting = converting,
            endpointVolume = volume,
        )
}
