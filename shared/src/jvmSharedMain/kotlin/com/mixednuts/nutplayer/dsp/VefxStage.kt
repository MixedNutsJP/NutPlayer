package com.mixednuts.nutplayer.dsp

import com.mixednuts.nutplayer.domain.audio.Vefx
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * VEFX。同時に掛かるのは1種類だけ（docs/adr/0013）。
 *
 * IIDX の内部仕様は非公開のため、**種類を借りた近似**であって再現ではない
 * （docs/07-audio-dsp.md §7）。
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

    fun configure(vefx: Vefx, sampleRateHz: Int) {
        sampleRate[0] = sampleRateHz
        val amount = (vefx as? Vefx.Modulated)?.depth?.value ?: 0f
        depth[0] = amount

        val perMs = sampleRateHz / 1000.0
        chorusBaseDelay[0] = CHORUS_BASE_MS * perMs
        chorusModDepth[0] = CHORUS_MOD_MS * amount * perMs
        flangerBaseDelay[0] = FLANGER_BASE_MS * perMs
        flangerModDepth[0] = FLANGER_MOD_MS * amount * perMs
        flangerFeedback[0] = FLANGER_MAX_FEEDBACK * amount
        mix[0] = MAX_MIX * amount

        chorusLfo.configure(CHORUS_LFO_HZ, sampleRateHz)
        flangerLfo.configure(FLANGER_LFO_HZ, sampleRateHz)
        gargleLfo.configure(GARGLE_LFO_HZ, sampleRateHz)

        distortionDrive[0] = 1f + DISTORTION_MAX_DRIVE * amount
        dcBlocker.configure(sampleRateHz)
        BiquadDesigner.lowPass(
            antiAlias,
            ANTI_ALIAS_HZ.coerceAtMost(sampleRateHz * BiquadDesigner.MAX_FREQUENCY_RATIO),
            sampleRateHz,
            q = 0.707,
        )

        compressorThresholdDb[0] = COMPRESSOR_MIN_THRESHOLD_DB -
            (COMPRESSOR_THRESHOLD_RANGE_DB * amount)
        compressorRatio[0] = 1f + COMPRESSOR_MAX_EXTRA_RATIO * amount
        compressorMakeupDb[0] = makeupDb(compressorThresholdDb[0], compressorRatio[0])
        envelope.configure(COMPRESSOR_ATTACK_S, COMPRESSOR_RELEASE_S, sampleRateHz)

        gargleDepth[0] = GARGLE_MAX_DEPTH * amount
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
    }

    /**
     * フレーム境界で1回だけ呼ぶ。LFO と包絡はチャンネル間で共有するため
     * （ステレオリンク。定位が動かない）。
     */
    fun advanceFrame(vefx: Vefx, frame: FloatArray, channelCount: Int) {
        when (vefx) {
            Vefx.Off, Vefx.EqOnly -> Unit
            is Vefx.Chorus -> chorusLfo.advance()
            is Vefx.Flanger -> flangerLfo.advance()
            is Vefx.Distortion -> Unit
            is Vefx.Compressor -> updateCompressorGain(frame, channelCount)
            is Vefx.Gargle -> gargleLfo.advance()
        }
    }

    /** 直前の [advanceFrame] で決まったゲイン。COMPRESSOR 用。 */
    private val frameGain = FloatArray(1) { 1f }

    fun process(vefx: Vefx, sample: Float, channel: Int): Float = when (vefx) {
        Vefx.Off, Vefx.EqOnly -> sample
        is Vefx.Chorus -> chorus(sample, channel)
        is Vefx.Flanger -> flanger(sample, channel)
        is Vefx.Distortion -> distortion(sample, channel)
        is Vefx.Compressor -> sample * frameGain[0]
        is Vefx.Gargle -> gargle(sample)
    }

    private fun chorus(sample: Float, channel: Int): Float {
        // チャンネルごとに 90 度ずらして広がりを作る。
        val offset = channel * (PI / 2.0)
        val delaySamples = chorusBaseDelay[0] + chorusModDepth[0] * chorusLfo.sine(offset)
        val wet = chorusDelay.read(channel, delaySamples)
        chorusDelay.write(channel, sample)
        return crossfade(sample, wet)
    }

    private fun flanger(sample: Float, channel: Int): Float {
        val offset = channel * (PI / 2.0)
        val delaySamples = flangerBaseDelay[0] + flangerModDepth[0] * flangerLfo.sine(offset)
        val wet = flangerDelay.read(channel, delaySamples)
        val feedback = flangerFeedback[0]
        flangerDelay.write(channel, sample + feedback * wet)
        // (1 - fb) を前置しないとコムの共振ピーク 1/(1-fb) をヘッドルームに献上する。
        return crossfade(sample, (1f - feedback) * wet)
    }

    private fun distortion(sample: Float, channel: Int): Float {
        val driven = sample * distortionDrive[0]
        val shaped = softClip(driven) / sqrt(distortionDrive[0])
        val blocked = dcBlocker.process(shaped, channel)
        return antiAliasStates[channel].process(blocked, antiAlias)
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

    private fun crossfade(dry: Float, wet: Float): Float {
        val m = mix[0]
        return sqrt(1f - m) * dry + sqrt(m) * wet
    }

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
        fun makeupDb(thresholdDb: Float, ratio: Float): Float =
            (-thresholdDb * (1f - 1f / ratio) - HEADROOM_DB).coerceIn(0f, MAX_MAKEUP_DB)
    }
}
