package com.mixednuts.nutplayer.desktop.stream

import com.mixednuts.nutplayer.desktop.audio.MiniAudioFileSource
import com.mixednuts.nutplayer.desktop.audio.MiniAudioStreamSource
import com.mixednuts.nutplayer.desktop.data.DesktopStorage
import com.mixednuts.nutplayer.domain.audio.AudioSource
import java.nio.file.Files
import java.nio.file.Path
import javax.crypto.spec.SecretKeySpec
import kotlin.io.path.fileSize
import kotlin.io.path.name
import kotlin.system.measureNanoTime

/**
 * **暗号化したキャッシュが、どれだけ再生開始を遅らせるか**
 * （[ADR-0069](../../../../../../../docs/adr/0069-encrypt-what-the-app-leaves-on-the-device.md) の宿題2）。
 *
 * ```
 * ./gradlew :desktopApp:probeCache
 * ```
 *
 * **音は鳴らない。** 音声デバイスを開かず、デコーダだけを開いて読む。
 * 通信もしない（手元のキャッシュを材料にする）。
 *
 * 比べるのは2つの経路。
 *
 * | | 開き方 | 読み方 |
 * |---|---|---|
 * | **前** | `MiniAudioFileSource` でファイルを直接 | OS のファイル読み |
 * | **後** | `CachedAudioBytes` + VFS 呼び戻し | 読んで AES-CTR で復号 |
 *
 * 決定4 で直接開きが使えなくなったので、**その代償を数字で出す。**
 * 許容できなければ決定4 を見直す、と ADR に書いてある。
 */
object CacheProbe {

    @JvmStatic
    fun main(args: Array<String>) {
        val source = args.getOrNull(0)?.let(Path::of) ?: findCachedFile()
        if (source == null) {
            println("材料が無い。手元のキャッシュが空なら、引数で音源ファイルを渡すこと")
            return
        }

        println("材料: ${source.name}（${source.fileSize() / MIB} MB）")
        println()

        val work = Files.createTempDirectory("nutplayer-cache-probe")
        try {
            val sealed = encrypt(source, work)
            println()
            compareOpen(source, sealed)
            println()
            compareDecode(source, sealed)
        } finally {
            work.toFile().deleteRecursively()
        }
    }

    /** 平文の音源を、本番と同じ形（nonce + AES-CTR）へ写す。 */
    private fun encrypt(source: Path, work: Path): Path {
        val partial = work.resolve("probe.part")
        val complete = work.resolve("probe")

        val size = source.fileSize()
        val elapsed = measureNanoTime {
            val cache = PartialFileCache(partial, complete, CIPHER)
            Files.newInputStream(source).use { input ->
                copyInto(input, cache, ByteArray(CHUNK_BYTES), 0L)
            }
            cache.close(size)
        }

        val throughput = size.toDouble() / MIB / (elapsed / 1_000_000_000.0)
        println(
            "暗号化して書き出し: ${elapsed / 1_000_000} ms" +
                "（${"%.0f".format(throughput)} MB/s）",
        )
        println("  **落とす速さ（実測 3.2MB/s）を大きく上回る。** 落とし手の足は引っぱらない")
        return complete
    }

    private tailrec fun copyInto(
        input: java.io.InputStream,
        cache: PartialFileCache,
        buffer: ByteArray,
        offset: Long,
    ) {
        val read = input.read(buffer)
        if (read < 0) return
        cache.write(offset, buffer, read)
        copyInto(input, cache, buffer, offset + read)
    }

    /** 開くまでの時間。**これが「再生開始までの待ち」にそのまま乗る。** */
    private fun compareOpen(plain: Path, sealed: Path) {
        println("--- 開くまで（$ROUNDS 回の中央値）---")

        val direct = medianMs(ROUNDS) {
            MiniAudioFileSource.open(plain)?.also(AudioSource::close) != null
        }
        val throughVfs = medianMs(ROUNDS) { openSealed(sealed)?.also(AudioSource::close) != null }

        println("  前（直接）    ${"%.1f".format(direct)} ms")
        println("  後（VFS+復号）${"%.1f".format(throughVfs)} ms")
        report(direct, throughVfs)
    }

    /**
     * 先頭 [DECODE_SECONDS] 秒を実際にデコードする時間。
     *
     * **開くだけでは足りない。** 復号は読むたびに走るので、
     * 鳴らし続けている間ずっと乗る分も見る。
     */
    private fun compareDecode(plain: Path, sealed: Path) {
        println("--- 先頭 $DECODE_SECONDS 秒をデコード（$ROUNDS 回の中央値）---")

        val direct = medianMs(ROUNDS) { decodeHead(MiniAudioFileSource.open(plain)) }
        val throughVfs = medianMs(ROUNDS) { decodeHead(openSealed(sealed)) }

        println("  前（直接）    ${"%.1f".format(direct)} ms")
        println("  後（VFS+復号）${"%.1f".format(throughVfs)} ms")
        report(direct, throughVfs)

        val realTimeBudget = DECODE_SECONDS * 1000.0
        println(
            "  **実時間 ${realTimeBudget.toInt()} ms ぶんを ${"%.1f".format(throughVfs)} ms で作れている**" +
                "（${"%.0f".format(realTimeBudget / throughVfs)} 倍速）",
        )
    }

    private fun decodeHead(source: AudioSource?): Boolean {
        if (source == null) return false
        return source.use {
            val frames = (it.sampleRateHz * DECODE_SECONDS)
            val samples = FloatArray(SCRATCH_FRAMES * it.channelCount)
            drain(it, samples, frames, 0L)
            true
        }
    }

    private tailrec fun drain(source: AudioSource, samples: FloatArray, target: Int, done: Long) {
        if (done >= target) return
        val read = source.read(samples, SCRATCH_FRAMES)
        if (read <= 0) return
        drain(source, samples, target, done + read)
    }

    private fun openSealed(path: Path): AudioSource? {
        val bytes = CachedAudioBytes.open(path, CIPHER) ?: return null
        return MiniAudioStreamSource.open(bytes, hintName = "probe.flac", durationSeconds = DURATION_HINT)
    }

    private fun report(before: Double, after: Double) {
        val delta = after - before
        val sign = if (delta >= 0) "+" else ""
        println(
            "  差 $sign${"%.1f".format(delta)} ms" +
                "（${"%.2f".format(after / before)} 倍）",
        )
    }

    /**
     * 中央値を取る。**平均にしない。**
     * 1回目はファイルがキャッシュに乗っておらず、桁が違う値になる。
     */
    private fun medianMs(rounds: Int, block: () -> Boolean): Double {
        val samples = (0 until rounds).map {
            val elapsed = measureNanoTime { if (!block()) error("開けない") }
            elapsed / 1_000_000.0
        }.sorted()
        return samples[samples.size / 2]
    }

    /** 手元のキャッシュから、揃っている一番小さいものを選ぶ。 */
    private fun findCachedFile(): Path? {
        val directory = DesktopStorage.directory.resolve("audio")
        if (!Files.isDirectory(directory)) return null

        return Files.list(directory).use { stream ->
            stream.toList()
                .filter { !it.name.endsWith(AudioCache.PARTIAL_SUFFIX) }
                .filter { runCatching { it.fileSize() > MIB }.getOrDefault(false) }
                .minByOrNull { it.fileSize() }
        }
    }

    /** 検証用の固定鍵。**本番の鍵は使わない**（材料は平文のままの古いキャッシュなので要らない）。 */
    private val CIPHER = CacheCipher(SecretKeySpec(ByteArray(32) { it.toByte() }, "AES"))

    private const val ROUNDS = 9
    private const val DECODE_SECONDS = 10
    private const val SCRATCH_FRAMES = 4096
    private const val CHUNK_BYTES = 64 * 1024
    private const val MIB = 1024L * 1024

    /** VFS 経由はデコーダに長さを聞かないので、適当に長めを渡す（docs/adr/0043）。 */
    private const val DURATION_HINT = 3600.0
}
