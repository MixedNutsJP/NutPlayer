package com.mixednuts.nutplayer.dsp

import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EffectMode
import kotlin.math.abs

/**
 * 信号連鎖（docs/07-audio-dsp.md §1）。
 *
 * ```
 * VEFX → EQ → Filter → OutputLimiter → SoftClipper
 * ```
 *
 * 効果量（[EffectSettings.intensity]）は**段を持たない**。
 * 出力音量ではなく各パラメータへ掛かる係数なので、[EffectSettings.resolved] で
 * 設定値へ畳んでから連鎖に渡す（docs/adr/0014）。各段は効果量の存在を知らない。
 *
 * 非線形段（DISTORTION / GARGLE / COMPRESSOR）を上流に置くのは、
 * 下流だと **EQ を動かすたびに歪みの量まで変わり、EQ が音量つまみのように振る舞う**ため。
 * コンプを EQ の後に置くと、低音を上げた瞬間に全体が沈む（ポンピング）。
 *
 * このクラスは media3 も android も import しない。端末なしで検証できる状態を保つ
 * （docs/06-coding-standards.md §7.4）。
 */
class EffectChain {

    private val equalizer = EqualizerStage()
    private val filter = FilterStage()
    private val vefxStage = VefxStage()
    private val limiter = OutputLimiter()
    private val softClipper = SoftClipper()

    /**
     * 適用中の設定。ブロック境界でのみ差し替わる（docs/06 §7.1）。
     *
     * [applied] は**畳む前**の設定を持つ。呼び出し側が参照の同一性で変更を検知するため、
     * 畳んだ結果を入れると毎バッファ再構築になってしまう。
     * [resolved] が効果量を織り込んだ実効値で、process はこちらだけを見る。
     */
    private val applied = arrayOfNulls<EffectSettings>(1)
    private val resolved = arrayOfNulls<EffectSettings>(1)
    private val sampleRate = IntArray(1) { 44_100 }

    /** チャンネルをまたいでピークを見るための一時領域。毎回確保しない。 */
    private val frameScratch = FloatArray(EffectFormat.MAX_CHANNELS)

    /**
     * 設定またはサンプリングレートが変わったときに呼ぶ。
     * オーディオスレッド上だがブロック境界なので、係数の再計算は許容される。
     */
    fun configure(settings: EffectSettings, sampleRateHz: Int) {
        val rateChanged = sampleRate[0] != sampleRateHz
        sampleRate[0] = sampleRateHz

        val effective = settings.resolved()

        // Bypass は EQ と Filter もバイパスする定義（docs/adr/0013・0071 決定5）。
        val bypassTone = effective.vefx.isBypassed
        equalizer.configure(
            if (bypassTone) EffectSettings.Default.equalizer else effective.equalizer,
            sampleRateHz,
        )
        filter.configure(
            if (bypassTone) EffectSettings.Default.filter else effective.filter,
            sampleRateHz,
        )
        vefxStage.configure(effective.vefx.effectiveRack, sampleRateHz)

        // プリアンプは掛けない。ブーストは素直に大きくし、
        // 超えた分だけ OutputLimiter がゲインを下げる。
        limiter.configure(sampleRateHz)

        if (rateChanged) {
            reset()
        }
        applied[0] = settings
        resolved[0] = effective
    }

    /** シークやトラック切替。前の曲の残響が漏れるとクリックになる。 */
    fun reset() {
        equalizer.reset()
        filter.reset()
        vefxStage.reset()
        limiter.reset()
    }

    val appliedSettings: EffectSettings? get() = applied[0]

    /**
     * インタリーブ PCM を破壊的に加工する。
     *
     * [samples] は `frame * channelCount + channel` の並び。
     */
    fun process(samples: FloatArray, frameCount: Int, channelCount: Int) {
        val settings = resolved[0] ?: return
        // **掛かっている深さの束だけを持ち回る。** Bypass なら無音の束になる。
        val rack = settings.vefx.effectiveRack

        // 振幅が増え得るのは、いずれかの段が実際に動いているときだけ。
        val amplifies = !equalizer.isBypassed || !filter.isBypassed || !rack.isSilent

        // repeat は inline なので、割り当ても余分な呼び出しも発生しない。
        repeat(frameCount) { frame ->
            val base = frame * channelCount

            // COMPRESSOR はチャンネルをまたいでピークを見る（ステレオリンク）。
            repeat(channelCount) { channel ->
                frameScratch[channel] = samples[base + channel]
            }
            vefxStage.advanceFrame(rack, frameScratch, channelCount)

            // 加工結果をいったん置く。リミッターはフレーム全体のピークを見るため。
            repeat(channelCount) { channel ->
                val afterVefx = vefxStage.process(rack, samples[base + channel], channel)
                val afterEqualizer = equalizer.process(afterVefx, channel)
                frameScratch[channel] = filter.process(afterEqualizer, channel)
            }

            if (amplifies) {
                // ゲインを下げて頭打ちにする。波形を折り曲げないので歪みが出ない。
                // 取りこぼした瞬間だけ SoftClipper が最後の砦になる。
                val limiterGain = limiter.nextGain(peakOf(channelCount, accumulator = 0f))
                repeat(channelCount) { channel ->
                    samples[base + channel] =
                        softClipper.process(frameScratch[channel] * limiterGain)
                }
            } else {
                // 何も加工していないなら振幅は増えない。素通しの経路で音を触らない。
                repeat(channelCount) { channel ->
                    samples[base + channel] = frameScratch[channel]
                }
            }
        }
    }

    /** チャンネル間のピーク。tailrec はループへ落ちるので割り当てが発生しない。 */
    private tailrec fun peakOf(channelCount: Int, channel: Int = 0, accumulator: Float): Float =
        if (channel >= channelCount) {
            accumulator
        } else {
            peakOf(channelCount, channel + 1, maxOf(accumulator, abs(frameScratch[channel])))
        }
}
