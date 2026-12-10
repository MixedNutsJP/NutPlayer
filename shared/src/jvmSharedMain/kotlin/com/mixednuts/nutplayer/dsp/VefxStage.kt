package com.mixednuts.nutplayer.dsp

import com.mixednuts.nutplayer.domain.audio.VefxRack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * VEFX。**8種類が同時に掛かる**（docs/adr/0071 決定2）。
 *
 * IIDX の内部仕様は非公開のため、**種類を借りた近似**であって再現ではない
 * （docs/07-audio-dsp.md §7）。
 *
 * ## 流れる順（docs/adr/0071 決定3）
 *
 * ```
 * COMPRESSOR → DISTORTION → GARGLE → CHORUS → FLANGER → ECHO → REVERB → REVERB EX
 * ```
 *
 * **画面の並びとは違う。** 画面は探しやすさで並べてある。
 * 非線形を上流に置くのは `EffectChain` の KDoc と同じ理由で、
 * 時間・空間系を最下流に置くのは**残響の尾を歪ませない**ため。
 *
 * **深さ 0 の段は飛ばす**（決定4）。何も掛けていないときに
 * 8段ぶんの CPU を使わない。
 *
 * 状態はすべてのエフェクト分を常に確保しておき、切り替えでは
 * `reset()` するだけにする。再生中に確保が走ると音飛びになるため。
 */
class VefxStage {

    private val chorusDelay = MultiChannelDelay(CHORUS_MAX_DELAY_MS)
    private val flangerDelay = MultiChannelDelay(FLANGER_MAX_DELAY_MS)
    private val chorusLfo = Lfo()
    private val flangerLfo = Lfo()
    private val gargleLfo = Lfo()
    private val envelope = EnvelopeFollower()
    private val dcBlocker = DcBlocker()
    private val antiAlias = BiquadCoefficients()
    private val antiAliasStates = Array(EffectFormat.MAX_CHANNELS) { BiquadState() }

    /** 設定から導いた係数。ブロック境界で書き換わる（docs/06 §7.1）。 */
    private val depth = FloatArray(1)
    private val sampleRate = IntArray(1) { 44_100 }
    private val chorusBaseDelay = DoubleArray(1)
    private val chorusModDepth = DoubleArray(1)
    private val flangerBaseDelay = DoubleArray(1)
    private val flangerModDepth = DoubleArray(1)
    private val flangerFeedback = FloatArray(1)
    private val mix = FloatArray(1)
    private val distortionDrive = FloatArray(1)
    private val compressorThresholdDb = FloatArray(1)
    private val compressorRatio = FloatArray(1)
    private val compressorMakeupDb = FloatArray(1)
    private val gargleDepth = FloatArray(1)

    // ---- 時間・空間系（docs/adr/0071 決定1）。遅延線は 2ch ぶんだけ確保する ----

    private val echoUnit = EchoUnit()
    private val reverbUnit = Reverberator(stereoDecorrelated = false)
    private val reverbExUnit = Reverberator(stereoDecorrelated = true)

    /** 1 ms あたりのサンプル数。レートが変わっても遅延線を作り直さずに換算する。 */
    private val samplesPerMs = DoubleArray(1)

    private val echoFeedback = FloatArray(1)
    private val echoMix = FloatArray(1)
    private val reverbFeedback = FloatArray(1)
    private val reverbMix = FloatArray(1)
    private val reverbExFeedback = FloatArray(1)
    private val reverbExMix = FloatArray(1)

    /** **段ごとに別の混ぜ量を持つ。** 1つの mix を共有していたのは1種類だけの頃の名残。 */
    private val chorusMix = FloatArray(1)
    private val flangerMix = FloatArray(1)

    /**
     * DISTORTION の dry/wet（docs/adr/0072 決定2）。
     *
     * **線形で混ぜる。** wet は原音と同じ波形が歪んだだけで相関があるため、
     * 等電力にすると `d=0.02` で 14% 混ざって過剰になる。
     */
    private val distortionMix = FloatArray(1)

    fun configure(rack: VefxRack, sampleRateHz: Int) {
        sampleRate[0] = sampleRateHz

        val perMs = sampleRateHz / 1000.0
        samplesPerMs[0] = perMs

        val chorusAmount = rack.chorus.value
        val flangerAmount = rack.flanger.value
        val distortionAmount = rack.distortion.value
        val compressorAmount = rack.compressor.value
        val gargleAmount = rack.gargle.value

        depth[0] = distortionAmount

        chorusBaseDelay[0] = CHORUS_BASE_MS * perMs
        chorusModDepth[0] = CHORUS_MOD_MS * chorusAmount * perMs
        flangerBaseDelay[0] = FLANGER_BASE_MS * perMs
        flangerModDepth[0] = FLANGER_MOD_MS * flangerAmount * perMs
        flangerFeedback[0] = FLANGER_MAX_FEEDBACK * flangerAmount
        /*
         * **深さの2乗で混ぜる**（docs/adr/0072 決定3）。
         *
         * 等電力クロスフェードは `√m` を wet に掛けるので、`m = MAX_MIX·d` だと
         * 深さ 2% で wet 振幅が 0.10 になる（実測 変化量 0.098）。
         * **スライダーの最初の1割で音の変化の大半が起きていた。**
         *
         * `m = MAX_MIX·d²` にすると `√m = √MAX_MIX·d` で**深さに比例する。**
         * 上端（d=1）は変わらない。
         */
        chorusMix[0] = MAX_MIX * chorusAmount * chorusAmount
        flangerMix[0] = MAX_MIX * flangerAmount * flangerAmount

        /** DISTORTION は線形で混ぜる（docs/adr/0072 決定2）。2乗にしない。 */
        distortionMix[0] = distortionAmount

        echoFeedback[0] = ECHO_MAX_FEEDBACK * rack.echo.value
        echoMix[0] = ECHO_MAX_MIX * rack.echo.value
        reverbFeedback[0] = REVERB_BASE_FEEDBACK + REVERB_FEEDBACK_RANGE * rack.reverb.value
        reverbMix[0] = REVERB_MAX_MIX * rack.reverb.value
        reverbExFeedback[0] = REVERB_BASE_FEEDBACK + REVERB_FEEDBACK_RANGE * rack.reverbEx.value
        reverbExMix[0] = REVERB_MAX_MIX * rack.reverbEx.value

        chorusLfo.configure(CHORUS_LFO_HZ, sampleRateHz)
        flangerLfo.configure(FLANGER_LFO_HZ, sampleRateHz)
        gargleLfo.configure(GARGLE_LFO_HZ, sampleRateHz)

        distortionDrive[0] = 1f + DISTORTION_MAX_DRIVE * distortionAmount
        dcBlocker.configure(sampleRateHz)
        BiquadDesigner.lowPass(
            antiAlias,
            ANTI_ALIAS_HZ.coerceAtMost(sampleRateHz * BiquadDesigner.MAX_FREQUENCY_RATIO),
            sampleRateHz,
            q = 0.707,
        )

        compressorThresholdDb[0] = COMPRESSOR_MIN_THRESHOLD_DB -
            (COMPRESSOR_THRESHOLD_RANGE_DB * compressorAmount)
        compressorRatio[0] = 1f + COMPRESSOR_MAX_EXTRA_RATIO * compressorAmount
        compressorMakeupDb[0] = makeupDb(compressorThresholdDb[0], compressorRatio[0])
        envelope.configure(COMPRESSOR_ATTACK_S, COMPRESSOR_RELEASE_S, sampleRateHz)

        gargleDepth[0] = GARGLE_MAX_DEPTH * gargleAmount
    }

    fun reset() {
        chorusDelay.clear()
        flangerDelay.clear()
        chorusLfo.reset()
        flangerLfo.reset()
        gargleLfo.reset()
        envelope.reset()
        dcBlocker.reset()
        antiAliasStates.forEach(BiquadState::reset)
        echoUnit.clear()
        reverbUnit.clear()
        reverbExUnit.clear()
    }

    /**
     * フレーム境界で1回だけ呼ぶ。LFO と包絡はチャンネル間で共有するため
     * （ステレオリンク。定位が動かない）。
     */
    fun advanceFrame(rack: VefxRack, frame: FloatArray, channelCount: Int) {
        // **掛かっている段だけ進める。** 止まっている LFO を回しても意味が無い。
        if (!rack.chorus.isZero) chorusLfo.advance()
        if (!rack.flanger.isZero) flangerLfo.advance()
        if (!rack.gargle.isZero) gargleLfo.advance()
        if (!rack.compressor.isZero) updateCompressorGain(frame, channelCount)
    }

    /** 直前の [advanceFrame] で決まったゲイン。COMPRESSOR 用。 */
    private val frameGain = FloatArray(1) { 1f }

    /**
     * 1サンプルを8段に通す（docs/adr/0071 決定2・3）。
     *
     * **掛かっていない段は飛ばす。** 判定は value class の比較1回なので、
     * 段を素通しさせるより安い。
     */
    fun process(rack: VefxRack, sample: Float, channel: Int): Float {
        val compressed = if (rack.compressor.isZero) sample else sample * frameGain[0]
        val distorted = if (rack.distortion.isZero) compressed else distortion(compressed, channel)
        val gargled = if (rack.gargle.isZero) distorted else gargle(distorted)
        val chorused = if (rack.chorus.isZero) gargled else chorus(gargled, channel)
        val flanged = if (rack.flanger.isZero) chorused else flanger(chorused, channel)
        val echoed = if (rack.echo.isZero) flanged else echo(flanged, channel)
        val reverbed = if (rack.reverb.isZero) echoed else reverb(echoed, channel)
        return if (rack.reverbEx.isZero) reverbed else reverbEx(reverbed, channel)
    }

    /**
     * ECHO（docs/07 §7.6）。
     *
     * **足し込みで混ぜる**（クロスフェードにしない）。原音を薄めると
     * 「やまびこが足された」ではなく「遠ざかった」ように聞こえる。
     */
    private fun echo(sample: Float, channel: Int): Float {
        if (!echoUnit.covers(channel)) return sample
        val wet = echoUnit.process(sample, channel, samplesPerMs[0], echoFeedback[0])
        return sample + echoMix[0] * wet
    }

    private fun reverb(sample: Float, channel: Int): Float {
        if (!reverbUnit.covers(channel)) return sample
        val wet = reverbUnit.process(sample, channel, samplesPerMs[0], reverbFeedback[0])
        return sample + reverbMix[0] * wet
    }

    private fun reverbEx(sample: Float, channel: Int): Float {
        if (!reverbExUnit.covers(channel)) return sample
        val wet = reverbExUnit.process(sample, channel, samplesPerMs[0], reverbExFeedback[0])
        return sample + reverbExMix[0] * wet
    }

    private fun chorus(sample: Float, channel: Int): Float {
        // チャンネルごとに 90 度ずらして広がりを作る。
        val offset = channel * (PI / 2.0)
        val delaySamples = chorusBaseDelay[0] + chorusModDepth[0] * chorusLfo.sine(offset)
        val wet = chorusDelay.read(channel, delaySamples)
        chorusDelay.write(channel, sample)
        return crossfade(sample, wet, chorusMix[0])
    }

    private fun flanger(sample: Float, channel: Int): Float {
        val offset = channel * (PI / 2.0)
        val delaySamples = flangerBaseDelay[0] + flangerModDepth[0] * flangerLfo.sine(offset)
        val wet = flangerDelay.read(channel, delaySamples)
        val feedback = flangerFeedback[0]
        flangerDelay.write(channel, sample + feedback * wet)

        /*
         * **共振ピークの補償を半分だけ掛ける**（docs/adr/0072 決定4）。
         *
         * コムの共振ピークは `1/(1-fb)`。`(1-fb)` を前置するとピークは収まるが、
         * **平均まで一緒に削る。** 深さ最大（fb=0.7）で wet が 30% まで落ち、
         * 振り切っても効かなかった（実測: 25% で 0.307、100% で 0.417）。
         *
         * `√(1-fb)` なら 0.55 まで戻り、ピークの献上も半分で済む。
         * **完全には外さない。** 外すとピークがそのままヘッドルームを食う。
         */
        return crossfade(sample, sqrt(1f - feedback) * wet, flangerMix[0])
    }

    /**
     * DISTORTION（docs/07 §7.3、docs/adr/0072 決定1・2）。
     *
     * **入力を折り返し点（2/3）に収める。** 整形器は `|u| ≥ 2/3` を ±1.0 に潰すので、
     * 素のまま通すと**ドライブを掛けていなくても**ピーク 0.7 の音楽が潰れる。
     *
     * **深さで原音と混ぜる。** 深さが動かすのがドライブ量だけだったころは、
     * 2% でも出力が 100% 加工後になり「薄く掛ける」ができなかった
     * （実測: 2% で +6.1 dB・変化量 1.081、100% で −0.9 dB・0.677 と**逆を向いていた**）。
     */
    private fun distortion(sample: Float, channel: Int): Float {
        val drive = distortionDrive[0]
        val driven = SHAPER_HEADROOM * drive * sample
        val shaped = softClip(driven) / sqrt(drive)
        val blocked = dcBlocker.process(shaped, channel)
        val filtered = antiAliasStates[channel].process(blocked, antiAlias)

        val m = distortionMix[0]
        return (1f - m) * sample + m * filtered
    }

    private fun gargle(sample: Float): Float {
        val wave = gargleLfo.triangle().toFloat()
        return sample * (1f - gargleDepth[0] * (1f - wave))
    }

    private fun updateCompressorGain(frame: FloatArray, channelCount: Int) {
        // ステレオリンク。左右で別々に潰すと定位が動く。
        val level = envelope.follow(peakOf(frame, channel = 0, channelCount, accumulator = 0f))
        if (level <= MIN_LEVEL) {
            frameGain[0] = 1f
            return
        }

        val levelDb = 20f * log10(level)
        val over = levelDb - compressorThresholdDb[0]
        val ratio = compressorRatio[0]
        val slope = 1f / ratio - 1f

        val reductionDb = when {
            over <= -KNEE_DB / 2f -> 0f
            over >= KNEE_DB / 2f -> over * slope
            else -> {
                val x = over + KNEE_DB / 2f
                slope * x * x / (2f * KNEE_DB)
            }
        }
        frameGain[0] = 10.0.pow(((reductionDb + compressorMakeupDb[0]) / 20f).toDouble()).toFloat()
    }

    /** 定ゲインクロスフェード。[m] は 0（原音のみ）〜1（効果のみ）。 */
    private fun crossfade(dry: Float, wet: Float, m: Float): Float =
        sqrt(1f - m) * dry + sqrt(m) * wet

    /**
     * チャンネル間のピーク。`tailrec` はループへ落ちるので割り当てが発生しない
     * （オーディオスレッドで `maxOf` を使うとボクシングが起きる）。
     */
    private tailrec fun peakOf(
        frame: FloatArray,
        channel: Int,
        channelCount: Int,
        accumulator: Float,
    ): Float = if (channel >= channelCount) {
        accumulator
    } else {
        peakOf(frame, channel + 1, channelCount, maxOf(accumulator, abs(frame[channel])))
    }

    private companion object {
        const val CHORUS_MAX_DELAY_MS = 40.0
        const val CHORUS_BASE_MS = 20.0
        const val CHORUS_MOD_MS = 6.0
        const val CHORUS_LFO_HZ = 0.6

        const val FLANGER_MAX_DELAY_MS = 6.0
        const val FLANGER_BASE_MS = 3.0
        const val FLANGER_MOD_MS = 2.5
        const val FLANGER_LFO_HZ = 0.25
        const val FLANGER_MAX_FEEDBACK = 0.7f

        const val MAX_MIX = 0.5f

        const val DISTORTION_MAX_DRIVE = 24f

        /**
         * 整形器へ入れる前に掛ける係数（docs/adr/0072 決定1）。
         *
         * **三次ソフトクリッパの折り返し点がちょうど 2/3 にある。**
         * 入力 [−1,1] をそのまま通すと、ドライブ 1.0（深さ 0）でも
         * 0.67 を超える音がハードクリップする。
         */
        const val SHAPER_HEADROOM = 2f / 3f
        const val ANTI_ALIAS_HZ = 16_000.0

        const val COMPRESSOR_MIN_THRESHOLD_DB = -6f
        const val COMPRESSOR_THRESHOLD_RANGE_DB = 24f
        const val COMPRESSOR_MAX_EXTRA_RATIO = 7f
        const val COMPRESSOR_ATTACK_S = 0.010
        const val COMPRESSOR_RELEASE_S = 0.150
        const val KNEE_DB = 6f

        /**
         * 戻したあとに残す余裕（docs/adr/0066 決定2）。
         *
         * 0 にすると 0 dBFS の素材が 0 dBFS で出てきて、リミッターの天井（0.95）に
         * 張り付く。**実測して決めた値**（docs/adr/0066 決定3 の表）。
         *
         * 3 dB では足りなかった（RMS +4.4 dB／ピークが天井に張り付いた）。
         * 包絡はピークではなく**その少し下**を漂うため、机上の計算より戻しすぎになる。
         */
        const val HEADROOM_DB = 6f

        /**
         * メイクアップの上限。
         *
         * いまの範囲（しきい値 −30 dB・8:1）では式の値が 23.25 dB なので**当たらない。**
         * しきい値や比の範囲を広げたときの歯止めとして置く。
         */
        const val MAX_MAKEUP_DB = 24f

        const val MIN_LEVEL = 1e-6f

        const val GARGLE_LFO_HZ = 20.0
        const val GARGLE_MAX_DEPTH = 0.9f

        /** ECHO（docs/07 §7.6）。**遅延量は深さで変えない。** */
        const val ECHO_MAX_FEEDBACK = 0.6f
        const val ECHO_MAX_MIX = 0.7f

        /**
         * REVERB / REVERB EX（docs/07 §7.7・§7.8）。
         *
         * **戻りを 1.0 に近づけすぎない。** 減衰しきらないと、
         * 曲が変わっても前の残響が残り続ける。
         */
        const val REVERB_BASE_FEEDBACK = 0.76f
        const val REVERB_FEEDBACK_RANGE = 0.08f
        const val REVERB_MAX_MIX = 0.5f

        /**
         * 三次ソフトクリッパ。tanh を使わないのは、96 kHz ステレオで毎秒 19 万回の
         * 超越関数呼び出しが無駄なため（docs/07-audio-dsp.md §7.3）。
         */
        fun softClip(input: Float): Float {
            val magnitude = abs(input)
            return when {
                magnitude < 1f / 3f -> 2f * input
                magnitude < 2f / 3f -> {
                    val t = 2f - 3f * magnitude
                    sign(input) * (3f - t * t) / 3f
                }
                else -> sign(input)
            }
        }

        /**
         * 潰したぶんを戻す量（docs/adr/0066 決定1）。
         *
         * **天井（0 dBFS）の音が入ったときに、出も天井付近へ戻る量**を出す。
         * `-threshold * (1 - 1/ratio)` がちょうど「0 dBFS での圧縮量」なので、
         * それを打ち消す。
         *
         * 以前は同じ式に 0.6 を掛けたうえ 6 dB で頭打ちにしていた。
         * **しきい値 −30 dB・8:1 では 26 dB 潰れるのに 6 dB しか戻らず、
         * 深くするほど静かになっていた**（2026-09-14 に実測。−12.0 dB）。
         *
         * [HEADROOM_DB] だけ残すのは、戻しきると後段の [OutputLimiter] が
         * 常時動き、**コンプの後ろでもう一段潰れる**ため（決定2）。
         */
        /**
         * 潰したぶんを戻す量（docs/adr/0066）。
         *
         * **[HEADROOM_DB] は深さで薄めない**（docs/adr/0072 決定5 は撤回した）。
         *
         * 深さで薄めると、浅いうちは「潰した分をそのまま戻す」ことになるが、
         * **包絡はピークではなくその少し下を漂うため、机上の計算より戻しすぎになる**
         * （ADR-0066 が実測で見つけたのと同じ罠）。
         * 実測では RMS が +4.1 dB まで持ち上がり、ピークが 25% からリミッターの
         * 天井に張り付いた。固定 6 dB の方がよい。
         */
        fun makeupDb(thresholdDb: Float, ratio: Float): Float =
            (-thresholdDb * (1f - 1f / ratio) - HEADROOM_DB).coerceIn(0f, MAX_MAKEUP_DB)
    }
}
