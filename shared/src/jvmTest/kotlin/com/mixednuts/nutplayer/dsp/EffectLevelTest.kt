package com.mixednuts.nutplayer.dsp

import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EffectMode
import com.mixednuts.nutplayer.domain.audio.VefxRack
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 各 VEFX が音量をどれだけ動かすか（docs/adr/0066 決定6）。
 *
 * **これが無かったから見落とした。** `docs/07-audio-dsp.md` §6.5 は
 * 「最大利得」しか持っておらず、ヘッドルームを守る観点だけで作られていた。
 * COMPRESSOR が深さ 100% で **−12 dB** 沈んでいたことに、
 * 利用者の報告（2026-09-14）まで誰も気づかなかった。
 *
 * **素材の大きさで結果が変わる**ので、控えめと大きめの2つで測る。
 * しきい値が固定である以上、大きい素材ほど深く潰れるのは正しい挙動。
 */
class EffectLevelTest {

    private val sampleRate = 44_100
    private val channels = 2

    @Test
    fun `EQ ONLY は音量を動かさない`() {
        SOURCE_PEAKS.forEach { peak ->
            val change = levelChangeDb(EffectMode.Active(VefxRack.Silent), peak)
            assertTrue("EQ ONLY がレベルを動かした: $change dB", abs(change) < 0.1f)
        }
    }

    @Test
    fun `コンプレッサーは深さ100パーセントでも音量を大きく変えない`() {
        SOURCE_PEAKS.forEach { peak ->
            val change = levelChangeDb(one(VefxRack(compressor = EffectAmount.Max)), peak)

            // **ここが壊れると「掛けると小さくなる」に戻る。**
            assertTrue(
                "コンプレッサー（素材ピーク $peak）のレベル差が大きすぎる: $change dB",
                change in -COMPRESSOR_TOLERANCE_DB..COMPRESSOR_TOLERANCE_DB,
            )
        }
    }

    @Test
    fun `他のエフェクトの減り方が設計の想定を超えない`() {
        // 下がること自体は効果の性質（docs/adr/0066 決定5）。
        // **どこまで下がってよいかを数字で固定する。**
        val limits = mapOf<EffectMode, Float>(
            one(VefxRack(chorus = EffectAmount.Max)) to 2f,
            one(VefxRack(flanger = EffectAmount.Max)) to 4f,
            one(VefxRack(distortion = EffectAmount.Max)) to 7f,
            one(VefxRack(gargle = EffectAmount.Max)) to 6f,
        )

        limits.forEach { (vefx, maximumDrop) ->
            SOURCE_PEAKS.forEach { peak ->
                val change = levelChangeDb(vefx, peak)
                assertTrue(
                    "$vefx （素材ピーク $peak）が想定以上に下がった: $change dB",
                    change > -maximumDrop,
                )
            }
        }
    }

    @Test
    fun `どのエフェクトも天井に張り付かない`() {
        val all = listOf(
            one(VefxRack(chorus = EffectAmount.Max)),
            one(VefxRack(flanger = EffectAmount.Max)),
            one(VefxRack(distortion = EffectAmount.Max)),
            one(VefxRack(compressor = EffectAmount.Max)),
            one(VefxRack(gargle = EffectAmount.Max)),
        )

        all.forEach { vefx ->
            SOURCE_PEAKS.forEach { peak ->
                val output = processed(vefx, peak)
                // 鳴り始めの一瞬は超えてよい。**ずっと張り付いていないこと**を見る。
                val ratio = output.count { abs(it) > 0.94f }.toFloat() / output.size
                assertTrue(
                    "$vefx （素材ピーク $peak）が天井に張り付いた: ${ratio * 100}%",
                    ratio < 0.01f,
                )
            }
        }
    }

    private fun levelChangeDb(vefx: EffectMode, sourcePeak: Float): Float {
        val input = music(sourcePeak)
        return db(rms(processed(vefx, sourcePeak))) - db(rms(input))
    }

    private fun processed(vefx: EffectMode, sourcePeak: Float): FloatArray {
        val output = music(sourcePeak)
        EffectChain().apply {
            configure(EffectSettings.Default.copy(vefx = vefx), sampleRate)
            process(output, output.size / channels, channels)
        }
        return output
    }

    /** 音楽に近い広帯域。3秒ぶん。ピークが [targetPeak] になるよう正規化する。 */
    private fun music(targetPeak: Float): FloatArray {
        val frames = sampleRate * 3
        val samples = FloatArray(frames * channels) { index ->
            val t = (index / channels).toDouble() / sampleRate
            val value = sin(2 * PI * 110 * t) +
                0.72 * sin(2 * PI * 440 * t) +
                0.48 * sin(2 * PI * 1_320 * t) +
                0.32 * sin(2 * PI * 3_500 * t)
            value.toFloat()
        }
        val scale = targetPeak / peak(samples)
        return FloatArray(samples.size) { samples[it] * scale }
    }

    private fun rms(samples: FloatArray): Float {
        var sum = 0.0
        samples.forEach { sum += it.toDouble() * it }
        return sqrt(sum / samples.size).toFloat()
    }

    private fun peak(samples: FloatArray): Float {
        var max = 0f
        samples.forEach { if (abs(it) > max) max = abs(it) }
        return max
    }

    private fun db(value: Float): Float =
        if (value <= 1e-9f) -120f else (20.0 * log10(value.toDouble())).toFloat()

    private companion object {

        /** 控えめな素材と、天井に近い素材。**両方で確かめる。** */
        val SOURCE_PEAKS = listOf(0.50f, 0.87f)

        /**
         * コンプレッサーに許すレベル差。
         *
         * 実測は +2.3 dB（控えめ）と −2.1 dB（大きめ）。
         * しきい値が固定である以上ゼロにはならないので、**±3 dB を上限とする。**
         */
        const val COMPRESSOR_TOLERANCE_DB = 3f
    }

    /** 1種類だけ掛けた束（docs/adr/0071 決定2）。 */
    private fun one(rack: VefxRack): EffectMode = EffectMode.Active(rack)
}
