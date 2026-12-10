package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectMode
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.VefxRack
import com.mixednuts.nutplayer.dsp.EffectChain
import com.mixednuts.nutplayer.desktop.ui.effect.VefxKind
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * **つまみの深さに対して、各段がどれだけ効くかを測る**（docs/adr/0072）。
 *
 * ```
 * ./gradlew :desktopApp:probeEffectSweep
 * ```
 *
 * **音は鳴らない。** 音声デバイスを開かず、`EffectChain` にバッファを通すだけ。
 * 通信もファイル書き込みも無い。
 *
 * ## 何を見るか
 *
 * | 指標 | 意味 |
 * |---|---|
 * | **変化量** | 加工後と原音の差の RMS ÷ 原音の RMS。**「どれだけ効いたか」** |
 * | 正味 RMS | 音量が上がったか下がったか |
 * | ピーク | 頭が潰れていないか |
 *
 * **変化量がつまみに対して素直に伸びているか**が要点。
 * 2% で跳ね上がるなら急すぎ、100% でも伸びないなら効かなすぎる。
 *
 * 素材は**その場で作る**（乱数の種を固定するので毎回同じ）。
 * 実音源に依存すると、キャッシュの中身で結果が変わる。
 */
object EffectSweepProbe {

    @JvmStatic
    fun main(args: Array<String>) {
        val source = makeSource()
        println("素材: ${FRAMES} フレーム / ${SAMPLE_RATE} Hz / 2ch")
        println("      ピーク ${"%.2f".format(peakOf(source))} (${db(peakOf(source))} dBFS)")
        println()

        println("深さ ->      2%      10%      25%      50%     100%")
        println("--- 変化量（加工後と原音の差 ÷ 原音。大きいほど効いている）---")
        VefxKind.entries.forEach { kind ->
            val cells = DEPTHS.joinToString("") { depth ->
                "%8.3f".format(changeRatio(source, kind, depth))
            }
            println("  ${kind.label.padEnd(10)}$cells")
        }

        println()
        println("--- 正味 RMS の変化（dB）。**掛けるほど静かになっていないか** ---")
        VefxKind.entries.forEach { kind ->
            val cells = DEPTHS.joinToString("") { depth ->
                "%8.1f".format(rmsChangeDb(source, kind, depth))
            }
            println("  ${kind.label.padEnd(10)}$cells")
        }

        println()
        println("--- ピーク（1.0 に張り付いていたら頭が潰れている）---")
        VefxKind.entries.forEach { kind ->
            val cells = DEPTHS.joinToString("") { depth ->
                "%8.3f".format(peakOf(processed(source, kind, depth)))
            }
            println("  ${kind.label.padEnd(10)}$cells")
        }

        println()
        println("**つまみに対して素直に伸びているか**を見る。")
        println("2% の欄が既に大きければ急すぎ、100% でも小さければ効かなすぎる。")
    }

    /** 深さ [depth] でこの段だけを掛けた結果。 */
    private fun processed(source: FloatArray, kind: VefxKind, depth: Float): FloatArray {
        val chain = EffectChain()
        chain.configure(
            EffectSettings.Default.copy(
                vefx = EffectMode.Active(kind.applyTo(VefxRack.Silent, EffectAmount.of(depth))),
            ),
            SAMPLE_RATE,
        )

        val buffer = source.copyOf()
        /*
         * **一度に通す。** 区切って通すと、遅延線の状態が繋がったままでも
         * リミッターの立ち上がりが区切りごとに入り、比較にならない。
         */
        chain.process(buffer, FRAMES, CHANNELS)
        return buffer
    }

    /**
     * 加工後と原音の差の RMS ÷ 原音の RMS。
     *
     * **音量の増減ではなく「どれだけ別の音になったか」を見る。**
     * 音量だけ下がった段と、波形が変わった段を区別できる。
     */
    private fun changeRatio(source: FloatArray, kind: VefxKind, depth: Float): Float {
        val result = processed(source, kind, depth)
        val difference = FloatArray(source.size) { result[it] - source[it] }
        return rmsOf(difference) / max(rmsOf(source), TINY)
    }

    private fun rmsChangeDb(source: FloatArray, kind: VefxKind, depth: Float): Float =
        db(rmsOf(processed(source, kind, depth))) - db(rmsOf(source))

    /**
     * 素材。**音楽に近い形にする。**
     *
     * 単音だと COMPRESSOR も DISTORTION も現実と違う反応をする。
     * 低音・中音・高音と雑音を混ぜ、強弱の山を付ける。
     */
    private fun makeSource(): FloatArray {
        val random = Random(SEED)
        val buffer = FloatArray(FRAMES * CHANNELS)

        (0 until FRAMES).forEach { frame ->
            val t = frame.toDouble() / SAMPLE_RATE
            // 2 秒周期で強弱を付ける。コンプが反応する山を作る。
            val envelope = 0.55 + 0.45 * sin(2.0 * Math.PI * 0.5 * t)
            val tone = sin(2.0 * Math.PI * 110.0 * t) * 0.5 +
                sin(2.0 * Math.PI * 440.0 * t) * 0.3 +
                sin(2.0 * Math.PI * 3_500.0 * t) * 0.12
            val noise = (random.nextFloat() - 0.5f) * 0.06f

            (0 until CHANNELS).forEach { channel ->
                // 左右をわずかにずらす。REVERB EX の左右差が潰れないように。
                val offset = if (channel == 0) 0.0 else 0.013
                val value = ((tone + offset) * envelope).toFloat() + noise
                buffer[frame * CHANNELS + channel] = value
            }
        }

        // ピークを -3 dBFS へ揃える。素材の音量で結果が変わらないように。
        val scale = TARGET_PEAK / max(peakOf(buffer), TINY)
        return FloatArray(buffer.size) { buffer[it] * scale }
    }

    private fun peakOf(samples: FloatArray): Float =
        samples.fold(0f) { acc, value -> max(acc, abs(value)) }

    private fun rmsOf(samples: FloatArray): Float =
        sqrt(samples.fold(0.0) { acc, value -> acc + value.toDouble() * value }.toFloat() / samples.size)

    private fun db(value: Float): Float = 20f * log10(max(value, TINY))

    private val DEPTHS = listOf(0.02f, 0.10f, 0.25f, 0.50f, 1.00f)

    private const val SAMPLE_RATE = 48_000
    private const val CHANNELS = 2

    /** 4 秒。コンプの包絡も残響の立ち上がりも収まる長さ。 */
    private const val FRAMES = SAMPLE_RATE * 4

    /** -3 dBFS。普通の音楽のピークに近い。 */
    private const val TARGET_PEAK = 0.7079f

    private const val TINY = 1e-9f
    private const val SEED = 20261211
}
