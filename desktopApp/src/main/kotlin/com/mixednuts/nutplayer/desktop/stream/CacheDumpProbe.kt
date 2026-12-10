package com.mixednuts.nutplayer.desktop.stream

import com.mixednuts.nutplayer.desktop.data.CacheKeyStore
import com.mixednuts.nutplayer.desktop.data.DesktopStorage
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.fileSize
import kotlin.io.path.name

/**
 * **保存されている暗号文が正しく復号できるか**を実ファイルで確かめる
 * （2026-12-11 の「オンラインだと曲が途中で飛ぶ」の追跡）。
 *
 * ```
 * ./gradlew :desktopApp:probeCacheDump -Ptrack=1576
 * ```
 *
 * **音は鳴らない。通信もしない。** 置き場のファイルを読んで復号するだけ。
 *
 * ## 何を見るか
 *
 * 1. **先頭が `fLaC` か。** 違えば鍵か nonce の取り違え
 * 2. **FLAC のフレーム同期語がどこまで続くか。** 途中から崩れていれば、
 *    そこが復号の壊れ始め。再生が止まった位置と突き合わせる
 *
 * FLAC のフレームは `0xFF 0xF8`（14bit の同期語 `11111111111110`）で始まる。
 * 完全な検証ではないが、**壊れ始めの位置を特定するには足りる。**
 */
object CacheDumpProbe {

    @JvmStatic
    fun main(args: Array<String>) {
        val directory = DesktopStorage.directory.resolve("audio")
        val target = args.getOrNull(0)

        if (target == null) {
            scanAll(directory)
            return
        }

        val file = pickFile(directory, target)
        if (file == null) {
            println("置き場にファイルが無い: $directory")
            return
        }

        println("対象: ${file.name}（${file.fileSize()} バイト）")

        val key = CacheKeyStore().loadOrCreate()
        if (key.isFresh) {
            println("**鍵が作りたて。** 既存のキャッシュは別の鍵で暗号化されているので読めない")
            return
        }

        val cipher = CacheCipher(key.secret)
        val bytes = CachedAudioBytes.open(file, cipher)
        if (bytes == null) {
            println("開けない")
            return
        }

        bytes.use { report(it) }
        decodeThroughVfs(file, cipher)
    }

    /** 置き場のファイルを全部見て、どれだけ壊れているかを数える。 */
    private fun scanAll(directory: Path) {
        val key = CacheKeyStore().loadOrCreate()
        if (key.isFresh) {
            println("**鍵が作りたて。** 既存のキャッシュは読めない")
            return
        }
        val cipher = CacheCipher(key.secret)

        val files = Files.list(directory).use { stream ->
            stream.toList().filter { !it.name.endsWith(AudioCache.PARTIAL_SUFFIX) }.sortedBy { it.name }
        }
        println("置き場のファイル: ${files.size} 件")
        println()

        val broken = files.count { file ->
            val ratio = decodeRatioOf(file, cipher)
            val verdict = when {
                ratio < 0 -> "**開けない**"
                ratio > 99.0 -> "OK"
                else -> "**壊れている**"
            }
            println("  ${file.name.padEnd(6)} ${"%6.1f".format(ratio)}%  $verdict")
            ratio <= 99.0
        }

        println()
        println("**$broken / ${files.size} 件が壊れている**")
    }

    /** 復号して直接デコードし、何%読めるかを返す。開けなければ負。 */
    private fun decodeRatioOf(file: Path, cipher: CacheCipher): Double {
        val bytes = CachedAudioBytes.open(file, cipher) ?: return -1.0
        val plain = Files.createTempFile("nutplayer-scan", ".flac")
        try {
            bytes.use { dump(it, plain) }
            val source = com.mixednuts.nutplayer.desktop.audio.MiniAudioFileSource.open(plain)
                ?: return -1.0
            return source.use {
                val samples = FloatArray(DECODE_FRAMES * it.channelCount)
                var decoded = 0L
                while (true) {
                    val read = it.read(samples, DECODE_FRAMES)
                    if (read <= 0) break
                    decoded += read
                }
                if (it.totalFrames > 0) decoded * 100.0 / it.totalFrames else -1.0
            }
        } finally {
            Files.deleteIfExists(plain)
        }
    }

    private fun report(bytes: CachedAudioBytes) {
        println("中身の長さ: ${bytes.totalBytes} バイト")

        val head = readAt(bytes, 0L, 4)
        val magic = String(head, Charsets.US_ASCII)
        println("先頭 4 バイト: \"$magic\" ${if (magic == "fLaC") "→ OK" else "→ **違う**"}")
        if (magic != "fLaC") {
            println("  **鍵か nonce が合っていない。** 全体が読めないはず")
            return
        }

        /*
         * **復号したものを実ファイルへ書き出し、デコーダに通す。**
         *
         * 同期語を数える当て推量より確実。最後まで読めれば置き場は無実で、
         * 途中で止まればそこが壊れ始め。
         */
        val plain = Files.createTempFile("nutplayer-dump", ".flac")
        try {
            val written = dump(bytes, plain)
            println("復号して書き出した: $written バイト")
            println()
            println("--- (1) 復号したものを直接開く ---")
            decodeAndReport(plain)
        } finally {
            Files.deleteIfExists(plain)
        }
    }

    /**
     * **(2) 同じファイルを VFS 経由で開く。** 再生時とまったく同じ経路。
     *
     * (1) が通って (2) が止まるなら、犯人は復号ではなく**読み出しの渡し方**。
     */
    private fun decodeThroughVfs(file: Path, cipher: CacheCipher) {
        println()
        println("--- (2) VFS 経由で開く（再生と同じ経路）---")

        val bytes = CachedAudioBytes.open(file, cipher)
        if (bytes == null) {
            println("開けない")
            return
        }

        val source = com.mixednuts.nutplayer.desktop.audio.MiniAudioStreamSource.open(
            bytes = bytes,
            hintName = "probe.flac",
            durationSeconds = DURATION_HINT,
        )
        if (source == null) {
            println("**デコーダが開けない**")
            return
        }

        source.use {
            println("形式: ${it.sampleRateHz} Hz / ${it.channelCount} ch")

            val samples = FloatArray(DECODE_FRAMES * it.channelCount)
            var decoded = 0L
            while (true) {
                val read = it.read(samples, DECODE_FRAMES)
                if (read <= 0) break
                decoded += read
            }
            println("デコードできた: $decoded フレーム")
            println(
                if (decoded > 20_000_000) {
                    "  → **最後まで読めた**"
                } else {
                    "  → **途中で止まった。読み出しの渡し方が原因。**"
                },
            )
        }
    }

    /** 復号しながら丸ごと書き出す。 */
    private fun dump(bytes: CachedAudioBytes, into: Path): Long {
        bytes.seek(0L)
        val arena = java.lang.foreign.Arena.ofConfined()

        return arena.use { scope ->
            val segment = scope.allocate(DUMP_CHUNK.toLong())
            Files.newOutputStream(into).use { out ->
                var total = 0L
                while (true) {
                    val read = bytes.read(segment, DUMP_CHUNK)
                    if (read <= 0) break
                    out.write(
                        segment.reinterpret(read.toLong())
                            .toArray(java.lang.foreign.ValueLayout.JAVA_BYTE),
                        0,
                        read,
                    )
                    total += read
                }
                total
            }
        }
    }

    /** デコーダに通して、何フレーム読めるかを数える。**音は鳴らない。** */
    private fun decodeAndReport(path: Path) {
        val source = com.mixednuts.nutplayer.desktop.audio.MiniAudioFileSource.open(path)
        if (source == null) {
            println("**デコーダが開けない。** 復号した中身が FLAC として壊れている")
            return
        }

        source.use {
            println("形式: ${it.sampleRateHz} Hz / ${it.channelCount} ch / 総フレーム ${it.totalFrames}")

            val samples = FloatArray(DECODE_FRAMES * it.channelCount)
            var decoded = 0L
            while (true) {
                val read = it.read(samples, DECODE_FRAMES)
                if (read <= 0) break
                decoded += read
            }

            val ratio = if (it.totalFrames > 0) decoded * 100.0 / it.totalFrames else 0.0
            println("デコードできた: $decoded フレーム（${"%.1f".format(ratio)}%）")
            println(
                if (ratio > 99.0) {
                    "  → **最後まで読めた。置き場は無実。**"
                } else {
                    "  → **途中で止まった。復号した中身が壊れている。**"
                },
            )
        }
    }

    /** FLAC のフレーム同期語 `11111111 111110xx` を数える。 */
    private fun syncCount(window: ByteArray): Int =
        (0 until window.size - 1).count { at ->
            (window[at].toInt() and 0xFF) == 0xFF && (window[at + 1].toInt() and 0xFC) == 0xF8
        }

    private fun readAt(bytes: CachedAudioBytes, offset: Long, length: Int): ByteArray {
        bytes.seek(offset)

        val arena = java.lang.foreign.Arena.ofConfined()
        return arena.use {
            val segment = it.allocate(length.toLong())
            val read = bytes.read(segment, length)
            if (read <= 0) {
                ByteArray(0)
            } else {
                segment.reinterpret(read.toLong()).toArray(java.lang.foreign.ValueLayout.JAVA_BYTE)
            }
        }
    }

    private fun pickFile(directory: Path, target: String?): Path? {
        if (!Files.isDirectory(directory)) return null

        return Files.list(directory).use { stream ->
            val all = stream.toList().filter { !it.name.endsWith(AudioCache.PARTIAL_SUFFIX) }
            target?.let { wanted -> all.firstOrNull { it.name == wanted } }
                ?: all.maxByOrNull { runCatching { it.fileSize() }.getOrDefault(0L) }
        }
    }

    private const val DUMP_CHUNK = 256 * 1024
    private const val DECODE_FRAMES = 4096

    /** VFS 経由はデコーダに長さを聞かないので、長めを渡す（docs/adr/0043）。 */
    private const val DURATION_HINT = 3600.0
}
