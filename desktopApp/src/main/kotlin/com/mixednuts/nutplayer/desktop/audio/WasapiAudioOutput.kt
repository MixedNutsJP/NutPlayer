package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.desktop.log.Log
import com.mixednuts.nutplayer.desktop.log.Milestone
import com.mixednuts.nutplayer.domain.audio.AudioOutput
import com.mixednuts.nutplayer.domain.audio.AudioOutputMode
import com.mixednuts.nutplayer.domain.audio.PlaybackVolume
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout

/**
 * WASAPI へ出す [AudioOutput]（docs/adr/0034）。
 *
 * 実体は `nutaudio.dll`。Kotlin 側はリングバッファへ書くだけで、
 * **リアルタイムスレッドは C 側に閉じている**。JVM への呼び戻しが無いので、
 * GC のポーズが音飛びにならない。
 */
class WasapiAudioOutput private constructor(
    private val handle: MemorySegment,
    private val arena: Arena,
    /**
     * **こちらが書いている形式。**
     *
     * **要求した値と必ず一致するので、食い違いの検出には使えない**（docs/adr/0083 決定6）。
     * miniaudio は `config.sampleRate` が 0 のときしか上書きせず、排他は要求どおりに
     * 開けなければ失敗し、共有はエンジンに変換させる。**どの経路でも要求値が返る。**
     *
     * 変換が挟まっているかを知りたいなら [nativeSampleRateHz] か
     * [isEngineConverting] と比べること。
     */
    override val sampleRateHz: Int,
    override val channelCount: Int,
    override val deviceName: String,
    /**
     * **機器が実際に受け取っている形式**（docs/adr/0049）。
     *
     * 共有モードでは Windows のミキサーが決めるので、[sampleRateHz] とは限らない。
     * 音源と一致していることが、ビットパーフェクトを謳える根拠になる。
     *
     * **食い違いを見るならこちら**（docs/adr/0083 決定6）。
     */
    val nativeSampleRateHz: Int,
    val nativeBitDepth: Int,
    /** 排他モードで開けたか。**要求どおりに開けたとは限らない。** */
    val isExclusive: Boolean,
    /**
     * APO（Windows の音の効果）を迂回できたか（docs/adr/0052）。
     *
     * 排他モードはエンジンを通らないので常に true。
     * **false のまま「ビットパーフェクト」と言わない。**
     */
    val isRaw: Boolean,
    /**
     * エンジンに変換させているか（docs/adr/0052）。
     *
     * 共有モードで音源のレートを混合形式が受け入れなかったときに true。
     * 鳴りはするが**ビットパーフェクトではない。**
     */
    val isEngineConverting: Boolean,
) : AudioOutput {

    /**
     * 機器の主音量（docs/adr/0052）。取れなければ null。
     *
     * **共有モードでは 1.0 でなければビットパーフェクトにならない。**
     * エンジンが標本へ掛けてから機器へ渡すため。[volume]（アプリ内）とは別物。
     * ユーザーがいつでも動かすので、**開いたときの値を持ち回らず都度読む。**
     */
    val endpointVolume: Float?
        get() = (NutAudioLibrary.outputEndpointVolume.invokeExact(handle) as Float)
            .takeIf { it >= 0f }

    /**
     * ネイティブへ渡す作業領域。**書き込みのたびに確保しない。**
     * 呼び出し元は1スレッドなので使い回して問題ない。
     */
    private val scratch: MemorySegment =
        arena.allocate(ValueLayout.JAVA_FLOAT, (SCRATCH_FRAMES.toLong() * channelCount))

    override val writableFrames: Int
        get() = NutAudioLibrary.outputWritable.invokeExact(handle) as Int

    override val pendingFrames: Int
        get() = NutAudioLibrary.outputPending.invokeExact(handle) as Int

    override val volume: PlaybackVolume
        get() = PlaybackVolume.of(NutAudioLibrary.outputVolume.invokeExact(handle) as Float)

    override fun setVolume(volume: PlaybackVolume) {
        NutAudioLibrary.outputSetVolume.invokeExact(handle, volume.value)
    }

    override val framesPlayed: Long
        get() = NutAudioLibrary.outputFramesPlayed.invokeExact(handle) as Long

    override val underrunCount: Long
        get() = NutAudioLibrary.outputUnderruns.invokeExact(handle) as Long

    /**
     * **再生スレッドが締切に間に合わなかった回数**（docs/adr/0050 の追記）。
     *
     * [underrunCount] とは別物。あちらはリングが枯れた回数で、
     * **リングが潤沢でも機器側で音が途切れることがある。**
     * 排他モードでのみ数える。
     */
    val lateEventCount: Long
        get() = NutAudioLibrary.outputLateEvents.invokeExact(handle) as Long

    /** 機器へ渡している1回ぶんのフレーム数。周期の実測値。 */
    val bufferFrames: Int
        get() = NutAudioLibrary.outputBufferFrames.invokeExact(handle) as Int

    override fun write(samples: FloatArray, offsetFrames: Int, frameCount: Int): Int {
        require(samples.size >= (offsetFrames + frameCount) * channelCount) {
            "samples が短い: ${samples.size} < ${(offsetFrames + frameCount) * channelCount}"
        }

        // 作業領域より多い要求は分けて渡す。ここで大きな確保をしたくない。
        val chunk = minOf(frameCount, SCRATCH_FRAMES)
        if (chunk <= 0) return 0

        MemorySegment.copy(
            samples,
            offsetFrames * channelCount,
            scratch,
            ValueLayout.JAVA_FLOAT,
            0L,
            chunk * channelCount,
        )
        return NutAudioLibrary.outputWrite.invokeExact(handle, scratch, chunk) as Int
    }

    override fun drain() {
        NutAudioLibrary.outputDrain.invokeExact(handle)
    }

    override fun flush() {
        NutAudioLibrary.outputFlush.invokeExact(handle)
    }

    override fun close() {
        NutAudioLibrary.outputClose.invokeExact(handle)
        arena.close()
    }

    companion object {

        /** 1回の [write] で渡せるフレーム数の上限。4096 は 44.1kHz で約 93ms。 */
        private const val SCRATCH_FRAMES = 4096

        /**
         * リングバッファの長さ。**時間で決める**（フレーム数で決めない）。
         *
         * 固定フレーム数にすると 96kHz でだけ余裕が半分以下になる。
         * ハイレゾとの混在が前提のライブラリなので、レートで挙動を変えない。
         */
        private const val RING_MILLIS = 500

        /**
         * `nutaudio.h` の `NUT_SHARE_*`。
         *
         * **共有 BP は素の共有と経路が違う**（docs/adr/0052）。
         * miniaudio ではなく自前の WASAPI を通り、`RAW` で APO を迂回する。
         */
        private const val SHARE_SHARED = 0
        private const val SHARE_EXCLUSIVE = 1
        private const val SHARE_SHARED_BP = 2

        private const val DEVICE_NAME_BYTES = 256

        /**
         * デバイスを開く。開けなければ null。
         *
         * **排他モードは要求した形式を機器が扱えなければ失敗する**（docs/adr/0035 決定4）。
         * 落とすかどうかは呼び出し側が決める。ここで黙って共有へ落とすと、
         * 「ビットパーフェクトのつもりが実は違った」を作ってしまう。
         */
        fun open(
            sampleRateHz: Int,
            channelCount: Int,
            mode: AudioOutputMode,
            deviceId: String = "",
        ): WasapiAudioOutput? {
            val shareMode = when (mode) {
                AudioOutputMode.ExclusiveBitPerfect -> SHARE_EXCLUSIVE
                AudioOutputMode.SharedBitPerfect -> SHARE_SHARED_BP
                AudioOutputMode.Shared -> SHARE_SHARED
            }

            val ringFrames = sampleRateHz * RING_MILLIS / 1000

            val arena = Arena.ofShared()
            val idSegment = arena.allocateFrom(deviceId)

            val handle = NutAudioLibrary.outputOpenDevice
                .invokeExact(idSegment, sampleRateHz, channelCount, shareMode, ringFrames) as MemorySegment
            if (handle.address() == 0L) {
                arena.close()
                return null
            }

            val actualRate = NutAudioLibrary.outputSampleRate.invokeExact(handle) as Int
            val actualChannels = NutAudioLibrary.outputChannels.invokeExact(handle) as Int

            val nameBuffer = arena.allocate(DEVICE_NAME_BYTES.toLong())
            NutAudioLibrary.outputDeviceName.invokeExact(handle, nameBuffer, DEVICE_NAME_BYTES) as Int

            val deviceName = nameBuffer.getString(0)

            val output = WasapiAudioOutput(
                handle = handle,
                arena = arena,
                sampleRateHz = actualRate,
                channelCount = actualChannels,
                deviceName = deviceName,
                nativeSampleRateHz = NutAudioLibrary.outputNativeSampleRate.invokeExact(handle) as Int,
                nativeBitDepth = NutAudioLibrary.outputNativeBits.invokeExact(handle) as Int,
                isExclusive = (NutAudioLibrary.outputIsExclusive.invokeExact(handle) as Int) != 0,
                isRaw = (NutAudioLibrary.outputIsRaw.invokeExact(handle) as Int) != 0,
                isEngineConverting =
                    (NutAudioLibrary.outputIsConverted.invokeExact(handle) as Int) != 0,
            )

            /*
             * **どの機器を、どの形式で開いたかは必ず残す。**
             *
             * 音が出ないときに最初に知りたいのがこれ。既定の出力が思っているものと
             * 違うのはよくあることで、アプリが黙っていると切り分けが始められない。
             *
             * **行を組み立てるのも、警告を出すかを決めるのも [OpenedOutputNotice]**
             * （docs/adr/0083 決定2）。ここで自前の比較を書くと物差しが2本になる。
             */
            val notice = OpenedOutputNotice.of(
                status = OutputStatus.of(output),
                channelCount = actualChannels,
                mode = mode,
                periodFrames = NutAudioLibrary.outputBufferFrames.invokeExact(handle) as Int,
            )
            if (notice.isWarning) {
                Log.warn(notice.text)
            } else {
                Log.milestone(Milestone.AUDIO, notice.text)
            }

            return output
        }
    }
}
