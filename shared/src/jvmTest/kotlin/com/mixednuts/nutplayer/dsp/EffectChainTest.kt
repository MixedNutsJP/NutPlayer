package com.mixednuts.nutplayer.dsp

import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EqualizerSettings
import com.mixednuts.nutplayer.domain.audio.FilterPosition
import com.mixednuts.nutplayer.domain.audio.GainDb
import com.mixednuts.nutplayer.domain.audio.EffectIntensity
import com.mixednuts.nutplayer.domain.audio.EffectMode
import com.mixednuts.nutplayer.domain.audio.VefxRack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * DSP は純 Kotlin なので端末なしで検証できる。これが方式 B を選んだ実利
 * （docs/adr/0012）。
 */
class EffectChainTest {

    private val chain = EffectChain()

    /**
     * [amplitude] の既定を 0.25 にしてあるのは、ブースト後も SoftClipper の
     * しきい値に触れないようにするため。実際の音楽もフルスケールの正弦波ではない。
     */
    private fun sine(
        frequencyHz: Double,
        sampleRateHz: Int,
        frames: Int,
        channels: Int = 2,
        amplitude: Float = 0.25f,
    ) = FloatArray(frames * channels) { index ->
        val frame = index / channels
        (amplitude * sin(2.0 * PI * frequencyHz * frame / sampleRateHz)).toFloat()
    }

    /** 過渡を避けて後半だけで測る。 */
    private fun rms(samples: FloatArray, channels: Int): Double {
        val start = samples.size / 2
        var sum = 0.0
        var index = start
        while (index < samples.size) {
            sum += samples[index].toDouble() * samples[index]
            index++
        }
        return sqrt(sum / (samples.size - start))
    }

    private fun settings(
        // EQ ONLY は「8つとも深さ 0」（docs/adr/0071 決定5）。
        vefx: EffectMode = EffectMode.Active(VefxRack.Silent),
        equalizer: EqualizerSettings = EqualizerSettings.Flat,
        filter: FilterPosition = FilterPosition.Bypass,
        intensity: EffectIntensity = EffectIntensity.Full,
    ) = EffectSettings(vefx, equalizer, filter, intensity)

    @Test
    fun `既定設定では入力がそのまま出る`() {
        chain.configure(EffectSettings.Default, 44_100)
        val input = sine(1_000.0, 44_100, frames = 512)
        val output = input.copyOf()

        chain.process(output, frameCount = 512, channelCount = 2)

        input.indices.forEach { index ->
            assertEquals("index=$index で素通しになっていない", input[index], output[index], 1e-6f)
        }
    }

    @Test
    fun `EQ ONLY でもフラットなら素通しになる`() {
        chain.configure(settings(), 44_100)
        val input = sine(1_000.0, 44_100, frames = 512)
        val output = input.copyOf()

        chain.process(output, frameCount = 512, channelCount = 2)

        input.indices.forEach { index ->
            assertEquals(input[index], output[index], 1e-6f)
        }
    }

    /** 設定 [equalizer] のもとで [frequencyHz] がどれだけ増減するかの比。 */
    private fun gainRatioAt(
        frequencyHz: Double,
        equalizer: EqualizerSettings,
        sampleRateHz: Int = 44_100,
        frames: Int = 16_384,
    ): Double {
        chain.configure(settings(equalizer = equalizer), sampleRateHz)
        chain.reset()
        val input = sine(frequencyHz, sampleRateHz, frames)
        val output = input.copyOf()
        chain.process(output, frameCount = frames, channelCount = 2)
        return rms(output, 2) / rms(input, 2)
    }

    @Test
    fun `Hi-Mid を 6 dB 上げるとその帯域だけ約2倍になる`() {
        val boosted = EqualizerSettings.Flat.copy(hiMid = GainDb.of(6f))

        val boostedBand = gainRatioAt(2_000.0, boosted)
        val untouchedBand = gainRatioAt(100.0, boosted)

        // +6 dB = 約2倍。
        assertEquals(
            "2 kHz と 100 Hz の差が +6 dB になっていない",
            2.0,
            boostedBand / untouchedBand,
            0.15,
        )
    }

    @Test
    fun `低域をブーストすると低域が実際に大きくなる`() {
        // 実機で「低域を上げても上がらず、全体が小さくなる」という指摘を受けて入れた。
        // 原因は最悪ケースのピークで全体を下げる自動プリアンプ（SoftClipper の KDoc 参照）。
        val boosted = EqualizerSettings.Flat.copy(low = GainDb.of(12f))

        val before = gainRatioAt(50.0, EqualizerSettings.Flat)
        val after = gainRatioAt(50.0, boosted)

        // +12 dB は約4倍。少なくとも3倍以上にはなること。
        assertTrue("低域が大きくなっていない (before=$before after=$after)", after > before * 3.0)
    }

    @Test
    fun `最大ブーストでも波形が歪まない`() {
        // 「MAX まで上げると音が割れる」という指摘を受けて入れた。
        // 波形整形（SoftClipper）だけだと倍音が出る。リミッターでゲインを下げる。
        val loud = EqualizerSettings(
            GainDb.of(12f), GainDb.of(12f), GainDb.of(12f), GainDb.of(12f),
        )
        chain.configure(settings(equalizer = loud), 44_100)
        chain.reset()

        // 解析窓にちょうど整数周期が入る周波数を選ぶ。
        // 半端だと DFT の漏れが倍音として計上され、DSP の歪みと区別できない。
        val analyzeFrames = 16_384
        val frequency = 44_100.0 * ANALYZE_CYCLES / analyzeFrames
        val frames = analyzeFrames * 2

        // まずリミッターが動かない小音量で、EQ 自体が歪みを生まないことを確かめる。
        val quiet = sine(frequency, 44_100, frames, amplitude = 0.02f)
        chain.process(quiet, frameCount = frames, channelCount = 2)
        val quietTail = quiet.copyOfRange(quiet.size / 2, quiet.size)
        val quietDistortion = totalHarmonicDistortion(quietTail, frequency, 44_100, channels = 2)
        assertTrue(
            "EQ 自体が歪んでいる (THD=${"%.2f".format(quietDistortion * 100)}%)",
            quietDistortion < 0.001,
        )

        // 次にリミッターが深く効く音量で測る。
        chain.reset()
        val output = sine(frequency, 44_100, frames, amplitude = 0.9f)
        chain.process(output, frameCount = frames, channelCount = 2)
        val tail = output.copyOfRange(output.size / 2, output.size)

        val distortion = totalHarmonicDistortion(tail, frequency, 44_100, channels = 2)
        // 波形整形だけだと数十%になる。ゲインを下げる方式なら基本波しか残らない。
        assertTrue("歪みが大きい (THD=${"%.2f".format(distortion * 100)}%)", distortion < 0.005)
        assertTrue("出力が天井を超えた", tail.maxOf { abs(it) } <= 1.0f)
    }

    /**
     * 基本波以外の成分の割合。正弦波を入れて測る。
     * 波形を折り曲げる処理を入れると倍音が生まれ、この値が跳ね上がる。
     */
    private fun totalHarmonicDistortion(
        samples: FloatArray,
        frequencyHz: Double,
        sampleRateHz: Int,
        channels: Int,
    ): Double {
        val frames = samples.size / channels
        val omega = 2.0 * PI * frequencyHz / sampleRateHz

        // 左チャンネルだけで測る。
        val real = (0 until frames).sumOf { samples[it * channels] * kotlin.math.cos(omega * it) }
        val imaginary =
            (0 until frames).sumOf { samples[it * channels] * kotlin.math.sin(omega * it) }
        val fundamental = 2.0 * sqrt(real * real + imaginary * imaginary) / frames

        val totalPower = (0 until frames)
            .sumOf { samples[it * channels].toDouble() * samples[it * channels] } / frames
        val fundamentalPower = fundamental * fundamental / 2.0
        val harmonicPower = (totalPower - fundamentalPower).coerceAtLeast(0.0)

        return sqrt(harmonicPower / fundamentalPower)
    }

    @Test
    fun `低域をブーストしても触っていない帯域は下がらない`() {
        // 「全体が小さくなる」の直接的な検証。
        val boosted = EqualizerSettings.Flat.copy(low = GainDb.of(12f))

        val before = gainRatioAt(6_000.0, EqualizerSettings.Flat)
        val after = gainRatioAt(6_000.0, boosted)

        assertEquals("触っていない 6 kHz が動いた", before, after, 0.02)
    }

    @Test
    fun `Low を下げるとその帯域だけ約半分になる`() {
        val cut = EqualizerSettings.Flat.copy(low = GainDb.of(-6f))

        val cutBand = gainRatioAt(50.0, cut)
        val untouchedBand = gainRatioAt(6_000.0, cut)

        assertEquals(
            "50 Hz と 6 kHz の差が -6 dB になっていない",
            0.5,
            cutBand / untouchedBand,
            0.1,
        )
    }

    @Test
    fun `Off は EQ も Filter もバイパスする`() {
        // Off を「加工前との A/B 比較スイッチ」にする定義（docs/adr/0013）。
        val loud = EqualizerSettings(
            GainDb.of(12f), GainDb.of(12f), GainDb.of(12f), GainDb.of(12f),
        )
        chain.configure(settings(vefx = EffectMode.Bypass(), equalizer = loud), 44_100)

        val input = sine(1_000.0, 44_100, frames = 512)
        val output = input.copyOf()
        chain.process(output, frameCount = 512, channelCount = 2)

        input.indices.forEach { index ->
            assertEquals(input[index], output[index], 1e-6f)
        }
    }

    @Test
    fun `全バンド最大ブーストでもクリップしない`() {
        val loud = EqualizerSettings(
            GainDb.of(12f), GainDb.of(12f), GainDb.of(12f), GainDb.of(12f),
        )
        chain.configure(settings(equalizer = loud), 44_100)

        listOf(50.0, 100.0, 400.0, 1_000.0, 2_000.0, 6_000.0, 12_000.0).forEach { frequency ->
            chain.reset()
            val output = sine(frequency, 44_100, frames = 8_192, amplitude = 1f)
            chain.process(output, frameCount = 8_192, channelCount = 2)

            val peak = output.maxOf { abs(it) }
            assertTrue("$frequency Hz でクリップした (peak=$peak)", peak <= 1.0f)
        }
    }

    @Test
    fun `Filter を掛けてもクリップしない`() {
        // Q=2 のレゾナンスは fc 付近で約 +6 dB のピークを持つ。
        listOf(-1f, -0.5f, 0.5f, 1f).forEach { position ->
            chain.configure(settings(filter = FilterPosition.of(position)), 44_100)
            chain.reset()

            val output = sine(1_000.0, 44_100, frames = 8_192, amplitude = 1f)
            chain.process(output, frameCount = 8_192, channelCount = 2)

            val peak = output.maxOf { abs(it) }
            assertTrue("position=$position でクリップした (peak=$peak)", peak <= 1.0f)
        }
    }

    @Test
    fun `ローパス全開で高域が落ちる`() {
        chain.configure(settings(filter = FilterPosition.of(-1f)), 44_100)

        val input = sine(10_000.0, 44_100, frames = 8_192)
        val output = input.copyOf()
        chain.process(output, frameCount = 8_192, channelCount = 2)

        val ratio = rms(output, 2) / rms(input, 2)
        assertTrue("10 kHz が落ちていない (ratio=$ratio)", ratio < 0.05)
    }

    @Test
    fun `ハイパス全開で低域が落ちる`() {
        chain.configure(settings(filter = FilterPosition.of(1f)), 44_100)

        val input = sine(100.0, 44_100, frames = 16_384)
        val output = input.copyOf()
        chain.process(output, frameCount = 16_384, channelCount = 2)

        val ratio = rms(output, 2) / rms(input, 2)
        assertTrue("100 Hz が落ちていない (ratio=$ratio)", ratio < 0.05)
    }

    @Test
    fun `サンプリングレートを変えても同じ周波数のゲインが一致する`() {
        val boosted = EqualizerSettings.Flat.copy(hiMid = GainDb.of(6f))

        val ratios = listOf(44_100, 48_000, 96_000).map { rate ->
            chain.configure(settings(equalizer = boosted), rate)
            chain.reset()
            val input = sine(2_000.0, rate, frames = rate / 4)
            val output = input.copyOf()
            chain.process(output, frameCount = rate / 4, channelCount = 2)
            rms(output, 2) / rms(input, 2)
        }

        // 係数が再計算されていなければカットオフがずれて比が揃わない。
        ratios.forEach { ratio ->
            assertEquals("レートによってゲインが違う: $ratios", ratios.first(), ratio, 0.02)
        }
    }

    @Test
    fun `効果量 50 パーセントで EQ のブーストが半分の dB になる`() {
        // 「効果量は各パラメータへ掛かる係数」の直接的な検証（docs/adr/0014）。
        val boosted = EqualizerSettings.Flat.copy(low = GainDb.of(12f))

        val full = gainRatioAt(50.0, boosted)
        val flat = gainRatioAt(50.0, EqualizerSettings.Flat)

        chain.configure(
            settings(equalizer = boosted, intensity = EffectIntensity.of(0.5f)),
            44_100,
        )
        chain.reset()
        val input = sine(50.0, 44_100, frames = 16_384)
        val output = input.copyOf()
        chain.process(output, frameCount = 16_384, channelCount = 2)
        val half = rms(output, 2) / rms(input, 2)

        // +12 dB の半分は +6 dB。dB 上で線形なので、比の対数がちょうど半分になる。
        val fullDb = 20.0 * log10(full / flat)
        val halfDb = 20.0 * log10(half / flat)
        assertEquals("効果量が dB 上で線形に効いていない", fullDb / 2.0, halfDb, 0.3)
    }

    @Test
    fun `効果量 50 パーセントで EQ のカットも半分の dB になる`() {
        // Dry/Wet ミックス方式だと素の音が埋め戻してカットが浅くなる。
        // 係数方式ならブーストと同じ精度で効く（docs/adr/0014）。
        val cut = EqualizerSettings.Flat.copy(low = GainDb.of(-12f))

        val flat = gainRatioAt(50.0, EqualizerSettings.Flat)
        val full = gainRatioAt(50.0, cut)

        chain.configure(settings(equalizer = cut, intensity = EffectIntensity.of(0.5f)), 44_100)
        chain.reset()
        val input = sine(50.0, 44_100, frames = 16_384)
        val output = input.copyOf()
        chain.process(output, frameCount = 16_384, channelCount = 2)
        val half = rms(output, 2) / rms(input, 2)

        val fullDb = 20.0 * log10(full / flat)
        val halfDb = 20.0 * log10(half / flat)
        assertEquals("カットが半分になっていない", fullDb / 2.0, halfDb, 0.3)
    }

    @Test
    fun `効果量 0 で完全に素通しになる`() {
        val loud = EqualizerSettings(
            GainDb.of(12f), GainDb.of(-12f), GainDb.of(12f), GainDb.of(-12f),
        )
        chain.configure(
            settings(
                vefx = EffectMode.Active(VefxRack(chorus = EffectAmount.Max)),
                equalizer = loud,
                filter = FilterPosition.of(-1f),
                intensity = EffectIntensity.of(0f),
            ),
            44_100,
        )

        val input = sine(1_000.0, 44_100, frames = 512)
        val output = input.copyOf()
        chain.process(output, frameCount = 512, channelCount = 2)

        input.indices.forEach { index ->
            assertEquals("index=$index で素通しになっていない", input[index], output[index], 1e-6f)
        }
    }

    @Test
    fun `左右が混ざらない`() {
        chain.configure(settings(equalizer = EqualizerSettings.Flat.copy(low = GainDb.of(6f))), 44_100)

        // 左だけ鳴らし、右は無音。
        val samples = FloatArray(2_048 * 2)
        (0 until 2_048).forEach { frame ->
            samples[frame * 2] = sin(2.0 * PI * 100.0 * frame / 44_100).toFloat()
        }
        chain.process(samples, frameCount = 2_048, channelCount = 2)

        val rightPeak = (0 until 2_048).maxOf { abs(samples[it * 2 + 1]) }
        assertEquals("右チャンネルに漏れている", 0f, rightPeak, 1e-6f)
    }

    @Test
    fun `VEFX 5種すべてでクリップせず無音入力は無音のまま`() {
        val depth = EffectAmount.Max
        val all = listOf(
            EffectMode.Active(VefxRack(chorus = depth)),
            EffectMode.Active(VefxRack(flanger = depth)),
            EffectMode.Active(VefxRack(distortion = depth)),
            EffectMode.Active(VefxRack(compressor = depth)),
            EffectMode.Active(VefxRack(gargle = depth)),
            EffectMode.Active(VefxRack(echo = depth)),
            EffectMode.Active(VefxRack(reverb = depth)),
            EffectMode.Active(VefxRack(reverbEx = depth)),
        )

        all.forEach { vefx ->
            chain.configure(settings(vefx = vefx), 44_100)
            chain.reset()

            val output = sine(1_000.0, 44_100, frames = 8_192, amplitude = 1f)
            chain.process(output, frameCount = 8_192, channelCount = 2)
            val peak = output.maxOf { abs(it) }
            assertTrue("$vefx でクリップした (peak=$peak)", peak <= 1.0f)

            chain.reset()
            val silence = FloatArray(1_024 * 2)
            chain.process(silence, frameCount = 1_024, channelCount = 2)
            assertTrue("$vefx で無音から音が出た", silence.all { abs(it) < 1e-3f })
        }
    }

    @Test
    fun `モノラルと 6 チャンネルでも落ちない`() {
        listOf(1, 2, 6).forEach { channels ->
            chain.configure(settings(vefx = EffectMode.Active(VefxRack(chorus = EffectAmount.Half))), 48_000)
            chain.reset()
            val samples = FloatArray(512 * channels) { 0.5f }
            chain.process(samples, frameCount = 512, channelCount = channels)
            assertTrue("channels=$channels で NaN が出た", samples.all { it.isFinite() })
        }
    }

    private companion object {
        /** 16,384 サンプル窓に入る周期数。約 1,001 Hz になる。 */
        const val ANALYZE_CYCLES = 372
    }
}
