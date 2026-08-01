package com.mixednuts.nutplayer.playback.effect

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.mixednuts.nutplayer.BuildConfig
import com.mixednuts.nutplayer.playback.effect.dsp.EffectChain
import com.mixednuts.nutplayer.playback.effect.dsp.EffectFormat
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * EQ / FX を挟む AudioProcessor。**media3 に触れる唯一の DSP クラス**
 * （docs/03-detailed-design.md §5.6）。
 *
 * 落とし穴が2つある。
 *
 * 1. **[isActive] は常に true を返す。** media3 は configure の直後に一度だけ
 *    評価し、false ならそのストリームの間ずっと処理器を外す。false にすると
 *    再生中にユーザーが EQ を有効にしても効かなくなる。
 *    バイパスは内部の高速パス（コピー）で表現する
 * 2. 非対応のエンコーディングでは [AudioProcessor.AudioFormat.NOT_SET] を返す。
 *    `UnhandledAudioFormatException` を投げると**再生自体が失敗する**
 */
@UnstableApi
@Singleton
class NutEffectAudioProcessor @Inject constructor(
    private val bus: EffectSettingsBus,
) : BaseAudioProcessor() {

    private val chain = EffectChain()

    /** 最大構成で1度だけ確保する。オーディオスレッドで割り当てない（docs/06 §7.2）。 */
    private val scratch = FloatArray(MAX_FRAMES_PER_BUFFER * EffectFormat.MAX_CHANNELS)

    override fun onConfigure(
        inputAudioFormat: AudioProcessor.AudioFormat,
    ): AudioProcessor.AudioFormat {
        val supported = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val withinLimits = inputAudioFormat.channelCount in 1..EffectFormat.MAX_CHANNELS &&
            inputAudioFormat.sampleRate <= EffectFormat.MAX_SAMPLE_RATE

        if (BuildConfig.DEBUG) {
            // 何が来るかは media3 のチェーン順に依存する（docs/07-audio-dsp.md §2）。
            // ハイレゾ音源で素通しに落ちていないかを実機で確かめるための手掛かり。
            Log.d(
                TAG,
                "onConfigure encoding=${inputAudioFormat.encoding} " +
                    "rate=${inputAudioFormat.sampleRate} ch=${inputAudioFormat.channelCount} " +
                    "supported=${supported && withinLimits}",
            )
        }

        if (!supported || !withinLimits) {
            // 黙って無効化する。例外を投げるとその音源が再生できなくなる。
            return AudioProcessor.AudioFormat.NOT_SET
        }

        chain.configure(bus.current(), inputAudioFormat.sampleRate)
        // 形式は変えない。後続の Sonic と AudioTrack に影響を与えないため。
        return inputAudioFormat
    }

    override fun onFlush() {
        // 前の曲のフィルタ記憶が残るとシーク直後にクリックやブーミングが出る。
        chain.reset()
    }

    override fun onReset() {
        chain.reset()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val format = inputAudioFormat
        val isFloat = format.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (isFloat) PcmCodec.BYTES_PER_FLOAT else PcmCodec.BYTES_PER_INT16

        // 設定の変化は参照の同一性で見る。等値比較よりも安く、変更時だけ再構築できる。
        val settings = bus.current()
        if (settings !== chain.appliedSettings) {
            chain.configure(settings, format.sampleRate)
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "applied vefx=${settings.vefx} eq=${settings.equalizer}")
            }
        }

        val output = replaceOutputBuffer(remaining)
        val totalSamples = remaining / bytesPerSample
        val channelCount = format.channelCount
        val maxSamplesPerPass = scratch.size - scratch.size % channelCount

        // scratch より大きいバッファが来ても分割して回す。
        val passes = (totalSamples + maxSamplesPerPass - 1) / maxSamplesPerPass
        repeat(passes) { pass ->
            val offset = pass * maxSamplesPerPass
            val samplesThisPass = minOf(maxSamplesPerPass, totalSamples - offset)
            val frames = samplesThisPass / channelCount

            if (isFloat) {
                PcmCodec.readFloat(inputBuffer, scratch, samplesThisPass)
                chain.process(scratch, frames, channelCount)
                PcmCodec.writeFloat(scratch, output, samplesThisPass)
            } else {
                PcmCodec.readInt16(inputBuffer, scratch, samplesThisPass)
                chain.process(scratch, frames, channelCount)
                PcmCodec.writeInt16(scratch, output, samplesThisPass)
            }
        }

        output.flip()
    }

    private companion object {
        /**
         * 1回で処理するフレーム数の上限。ExoPlayer のバッファはこれより小さいが、
         * 大きい場合に備えて分割して回す。8ch でも 256 KB 程度。
         */
        const val MAX_FRAMES_PER_BUFFER = 4_096

        const val TAG = "NutEffect"
    }
}
