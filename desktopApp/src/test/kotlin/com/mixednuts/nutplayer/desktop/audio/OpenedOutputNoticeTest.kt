package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.audio.AudioOutputMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 出力を開いたときの1行（docs/adr/0083 決定3・4）。
 *
 * **かつてここには「要求レートと実際のレートが違えば警告」という検査があった。**
 * `nut_output_sample_rate` は要求値を返すので**一生発火しなかった**。
 * 同じ間違いを繰り返さないよう、**比べる相手が機器側であること**を縛る。
 */
class OpenedOutputNoticeTest {

    private fun statusOf(
        streamSampleRateHz: Int = 96_000,
        nativeSampleRateHz: Int = 96_000,
        nativeBitDepth: Int = 32,
        isExclusive: Boolean = false,
        isRaw: Boolean = true,
        isEngineConverting: Boolean = false,
        endpointVolume: Float? = 1.0f,
    ) = OutputStatus(
        deviceName = "スピーカー (TOPPING USB DAC)",
        isExclusive = isExclusive,
        streamSampleRateHz = streamSampleRateHz,
        nativeSampleRateHz = nativeSampleRateHz,
        nativeBitDepth = nativeBitDepth,
        isRaw = isRaw,
        isEngineConverting = isEngineConverting,
        endpointVolume = endpointVolume,
    )

    private fun noticeOf(
        status: OutputStatus = statusOf(),
        mode: AudioOutputMode = AudioOutputMode.Shared,
        periodFrames: Int = 960,
    ) = OpenedOutputNotice.of(
        status = status,
        channelCount = 2,
        mode = mode,
        periodFrames = periodFrames,
    )

    // ---- 行の中身（決定3） ------------------------------------------------

    @Test
    fun `機器が受け取っている形式も書く`() {
        val notice = noticeOf(
            status = statusOf(nativeSampleRateHz = 48_000, nativeBitDepth = 32),
        )

        assertTrue(notice.text, notice.text.contains("機器=48000Hz/32bit"))
    }

    @Test
    fun `周期をミリ秒に直して書く`() {
        val notice = noticeOf(periodFrames = 960)

        assertTrue(notice.text, notice.text.contains("960 frames（10.0ms）"))
    }

    @Test
    fun `変換の有無を書く`() {
        assertTrue(noticeOf(status = statusOf(isEngineConverting = true)).text.contains("変換=あり"))
        assertTrue(noticeOf(status = statusOf(isEngineConverting = false)).text.contains("変換=なし"))
    }

    /** 読めないものを**一致していることにしない。** */
    @Test
    fun `機器の形式が読めなければ不明と書く`() {
        val notice = noticeOf(status = statusOf(nativeSampleRateHz = 0, nativeBitDepth = 0))

        assertTrue(notice.text, notice.text.contains("機器=不明"))
    }

    @Test
    fun `AUDIO で始まり機器名とモードが入る`() {
        val notice = noticeOf(mode = AudioOutputMode.Shared)

        assertTrue(notice.text, notice.text.startsWith("AUDIO [スピーカー (TOPPING USB DAC),"))
        assertTrue(notice.text, notice.text.contains("96000Hz, 2ch, Shared,"))
    }

    // ---- 警告を出す条件（決定3・4） ---------------------------------------

    /** **変換は不具合ではない。** 素の共有では黙る。 */
    @Test
    fun `素の共有では変換が挟まっても警告しない`() {
        val notice = noticeOf(
            status = statusOf(
                streamSampleRateHz = 96_000,
                nativeSampleRateHz = 48_000,
                isEngineConverting = true,
                isRaw = false,
            ),
            mode = AudioOutputMode.Shared,
        )

        assertFalse(notice.text, notice.isWarning)
    }

    /** **BP を謳っているのに成立していないときだけ警告する。** */
    @Test
    fun `排他でレートが食い違えば警告する`() {
        val notice = noticeOf(
            status = statusOf(
                streamSampleRateHz = 96_000,
                nativeSampleRateHz = 48_000,
                isExclusive = true,
            ),
            mode = AudioOutputMode.ExclusiveBitPerfect,
        )

        assertTrue(notice.text, notice.isWarning)
        assertTrue(notice.text, notice.text.contains("BP 不成立"))
        assertTrue(notice.text, notice.text.contains(BitPerfectObstacle.RATE_MISMATCH.name))
    }

    /** 共有 BP は**リサンプルを許容する**（docs/adr/0052 決定7）。 */
    @Test
    fun `共有BP はレートが違っても許容されるので警告しない`() {
        val notice = noticeOf(
            status = statusOf(
                streamSampleRateHz = 96_000,
                nativeSampleRateHz = 48_000,
                isEngineConverting = true,
                isRaw = true,
                endpointVolume = 1.0f,
            ),
            mode = AudioOutputMode.SharedBitPerfect,
        )

        assertFalse(notice.text, notice.isWarning)
    }

    /** 共有 BP でも APO が乗っていれば**許容しない。** */
    @Test
    fun `共有BP で音響効果が乗っていれば警告する`() {
        val notice = noticeOf(
            status = statusOf(isRaw = false),
            mode = AudioOutputMode.SharedBitPerfect,
        )

        assertTrue(notice.text, notice.isWarning)
        assertTrue(notice.text, notice.text.contains(BitPerfectObstacle.EFFECTS_APPLIED.name))
    }

    @Test
    fun `すべて揃っていれば警告しない`() {
        val notice = noticeOf(
            status = statusOf(isExclusive = true),
            mode = AudioOutputMode.ExclusiveBitPerfect,
        )

        assertFalse(notice.text, notice.isWarning)
    }

    // ---- 死んだ検査を復活させない（決定6） ---------------------------------

    /**
     * **要求レートは比較に使わない。**
     *
     * `streamSampleRateHz` は要求値と必ず一致するので、これを見る検査は発火しない。
     * ここが落ちたら、**また同じ死んだ検査を書いている。**
     */
    @Test
    fun `書いている形式と機器の形式が同じなら警告しない`() {
        val notice = noticeOf(
            status = statusOf(streamSampleRateHz = 44_100, nativeSampleRateHz = 44_100),
            mode = AudioOutputMode.ExclusiveBitPerfect,
        )

        assertFalse(notice.text, notice.isWarning)
    }

    @Test
    fun `レートが 0 でも落ちない`() {
        val notice = noticeOf(status = statusOf(streamSampleRateHz = 0, nativeSampleRateHz = 0))

        assertTrue(notice.text, notice.text.contains("（?ms）"))
    }

    @Test
    fun `警告でなければ本文に BP 不成立 が入らない`() {
        assertEquals(false, noticeOf().text.contains("!!"))
    }
}
