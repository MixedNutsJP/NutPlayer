package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.audio.AudioSource
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout
import java.nio.file.Path

/**
 * ローカルのファイルを読む [AudioSource]。
 *
 * デコードは miniaudio 同梱の dr_flac / dr_mp3 / dr_wav。
 * 出力は常に 32bit float で、**サンプリングレートは元のまま**にしてある。
 * ここでリサンプルすると、ハイレゾをそのまま出すという狙いが入口で崩れる
 * （docs/adr/0035）。
 */
class MiniAudioFileSource private constructor(
    private val handle: MemorySegment,
    private val arena: Arena,
    override val sampleRateHz: Int,
    override val channelCount: Int,
    override val totalFrames: Long,
) : AudioSource {

    private val scratch: MemorySegment =
        arena.allocate(ValueLayout.JAVA_FLOAT, (SCRATCH_FRAMES.toLong() * channelCount))

    override fun read(samples: FloatArray, frameCount: Int): Int {
        require(samples.size >= frameCount * channelCount) {
            "samples が短い: ${samples.size} < ${frameCount * channelCount}"
        }

        val chunk = minOf(frameCount, SCRATCH_FRAMES)
        if (chunk <= 0) return 0

        val read = NutAudioLibrary.decoderRead.invokeExact(handle, scratch, chunk) as Int
        if (read > 0) {
            MemorySegment.copy(scratch, ValueLayout.JAVA_FLOAT, 0L, samples, 0, read * channelCount)
        }
        return read
    }

    override fun seekToFrame(frame: Long): Boolean =
        (NutAudioLibrary.decoderSeek.invokeExact(handle, frame) as Int) != 0

    override fun close() {
        NutAudioLibrary.decoderClose.invokeExact(handle)
        arena.close()
    }

    companion object {

        private const val SCRATCH_FRAMES = 4096

        /** 開けなければ null。対応していない形式・壊れたファイル・存在しないパス。 */
        fun open(path: Path): MiniAudioFileSource? {
            val arena = Arena.ofShared()

            // パスは UTF-8 で渡す。日本語のファイル名が普通にあるため、
            // プラットフォームの既定エンコーディングに任せない。
            val pathSegment = arena.allocateFrom(path.toAbsolutePath().toString())

            val handle = NutAudioLibrary.decoderOpen.invokeExact(pathSegment) as MemorySegment
            if (handle.address() == 0L) {
                arena.close()
                return null
            }

            return MiniAudioFileSource(
                handle = handle,
                arena = arena,
                sampleRateHz = NutAudioLibrary.decoderSampleRate.invokeExact(handle) as Int,
                channelCount = NutAudioLibrary.decoderChannels.invokeExact(handle) as Int,
                totalFrames = NutAudioLibrary.decoderTotalFrames.invokeExact(handle) as Long,
            )
        }
    }
}
