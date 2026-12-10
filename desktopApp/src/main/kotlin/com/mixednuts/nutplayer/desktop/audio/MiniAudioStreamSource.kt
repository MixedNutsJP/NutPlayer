package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.desktop.stream.AudioBytes
import com.mixednuts.nutplayer.domain.audio.AudioSource
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType

/**
 * サーバ上の音源を**落とし切らずに**読む [AudioSource]（docs/adr/0043）。
 *
 * 中身は [MiniAudioFileSource] と同じ miniaudio のデコーダで、
 * **バイトの出どころだけが違う。**
 *
 * ```
 * miniaudio ──(C の VFS)──▶ 呼び戻し ──▶ AudioBytes ──▶ 暗号化したキャッシュ
 * ```
 *
 * 呼び戻しが走るのは **`read` を呼んだスレッド**、つまりデコードスレッド。
 * リアルタイムスレッドからは呼ばれないので、`nutaudio.h` 冒頭の約束は破っていない。
 *
 * **出どころは [AudioBytes] が決める**（docs/adr/0069 決定4）。落としながら読む
 * （`RemoteAudioBytes`）のか、揃ったものを読む（`CachedAudioBytes`）のかを
 * ここは知らない。暗号化する前は揃ったものを [MiniAudioFileSource] で直接開いていたが、
 * **miniaudio は暗号文を読めない**ので、どちらもこの経路に乗せた。
 *
 * 開いた [AudioBytes] は**この器が引き取る。** [close] で一緒に畳む。
 */
class MiniAudioStreamSource private constructor(
    private val handle: MemorySegment,
    private val arena: Arena,
    private val bytes: AudioBytes,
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
        // 順序を守る。デコーダを閉じてからでないと、解放済みの呼び戻しへ飛ぶ。
        NutAudioLibrary.decoderClose.invokeExact(handle)
        arena.close()
        bytes.close()
    }

    companion object {

        private const val SCRATCH_FRAMES = 4096

        private val lookup: MethodHandles.Lookup = MethodHandles.lookup()

        /*
         * **名前引きなので、改名すると静かに壊れる**（docs/adr/0060 決定2）。
         * コンパイルも起動も通り、曲を鳴らした瞬間に `NoSuchMethodException` になる。
         * 難読化する配布物では `proguard-rules.pro` の keep が要る。
         *
         * 引くのは**インターフェース**（docs/adr/0069 決定4）。実装が2つに増えたので、
         * 具象クラスで引くと片方しか渡せない。
         */
        private val readMethod: MethodHandle = lookup.findVirtual(
            AudioBytes::class.java,
            "read",
            MethodType.methodType(Integer.TYPE, MemorySegment::class.java, Integer.TYPE),
        )

        private val seekMethod: MethodHandle = lookup.findVirtual(
            AudioBytes::class.java,
            "seek",
            MethodType.methodType(Integer.TYPE, java.lang.Long.TYPE),
        )

        /**
         * 開く。開けなければ null（[bytes] もそこで畳む）。
         *
         * [hintName] は形式の当たりを付けるためのファイル名。拡張子しか見ない。
         *
         * [durationSeconds] は**サーバが持っている曲の長さ**。
         * デコーダに長さを聞かない理由は [totalFramesOf] を参照。
         */
        fun open(bytes: AudioBytes, hintName: String, durationSeconds: Double): MiniAudioStreamSource? {
            val arena = Arena.ofShared()

            val handle = runCatching {
                val readStub = NutAudioLibrary.upcallStub(
                    readMethod.bindTo(bytes),
                    NutAudioLibrary.streamReadDescriptor,
                    arena,
                )
                val seekStub = NutAudioLibrary.upcallStub(
                    seekMethod.bindTo(bytes),
                    NutAudioLibrary.streamSeekDescriptor,
                    arena,
                )
                val hint = arena.allocateFrom(hintName)

                NutAudioLibrary.decoderOpenStream
                    .invokeExact(readStub, seekStub, bytes.totalBytes, hint) as MemorySegment
            }.getOrNull()

            if (handle == null || handle.address() == 0L) {
                arena.close()
                bytes.close()
                return null
            }

            val sampleRateHz = NutAudioLibrary.decoderSampleRate.invokeExact(handle) as Int
            return MiniAudioStreamSource(
                handle = handle,
                arena = arena,
                bytes = bytes,
                sampleRateHz = sampleRateHz,
                channelCount = NutAudioLibrary.decoderChannels.invokeExact(handle) as Int,
                totalFrames = totalFramesOf(durationSeconds, sampleRateHz),
            )
        }

        /**
         * 長さを**曲の情報から出す。デコーダに聞かない。**
         *
         * mp3 の長さは `ma_dr_mp3_get_pcm_frame_count` が全フレームを走査して数える。
         * ファイルなら数十 ms で済むが、**ストリームでは開いた瞬間に全部落とすことになり、
         * 落とし切ってから鳴らす形に逆戻りする。**
         *
         * この値の用途はシーク位置の頭打ちだけで、画面のシークバーも
         * `Track.durationSeconds` を見ている。ここを揃えておく方が筋が通る。
         */
        private fun totalFramesOf(durationSeconds: Double, sampleRateHz: Int): Long =
            if (durationSeconds <= 0.0 || sampleRateHz <= 0) 0L
            else (durationSeconds * sampleRateHz).toLong()
    }
}
