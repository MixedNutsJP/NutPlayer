package com.mixednuts.nutplayer.desktop.stream

import java.lang.foreign.MemorySegment
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.concurrent.atomic.AtomicLong

/**
 * 揃ったキャッシュを**復号しながら**読む（docs/adr/0069 決定4）。
 *
 * 暗号化する前は `MiniAudioFileSource` でファイルを直接開いていた（実測 41ms）。
 * miniaudio は暗号文を読めないので、**揃った側も VFS 経由にする。**
 *
 * ファイルの形は [PartialFileCache] と同じ。
 *
 * ```
 * [0, 16)          nonce（平文）
 * [16, 16 + n)     AES-256-CTR で暗号化した中身 n バイト
 * ```
 *
 * 落としながら読む [RemoteAudioBytes] と違い、**待ち合わせも落とし手も要らない。**
 * 全部手元にあるので、読んで復号するだけ。
 */
class CachedAudioBytes private constructor(
    private val channel: FileChannel,
    private val cipher: CacheCipher,
    private val nonce: ByteArray,
    override val totalBytes: Long,
) : AudioBytes {

    /** デコーダが次に読む位置。**中身の位置**で、ファイル上の位置ではない。 */
    private val cursor = AtomicLong(0L)

    override fun read(buffer: MemorySegment, bytesToRead: Int): Int =
        runCatching { readInto(buffer, bytesToRead) }.getOrDefault(FAILED)

    override fun seek(absoluteOffset: Long): Int {
        if (absoluteOffset < 0L) return 0
        cursor.set(absoluteOffset)
        return 1
    }

    private fun readInto(buffer: MemorySegment, bytesToRead: Int): Int {
        if (bytesToRead <= 0) return 0

        val position = cursor.get()
        if (position >= totalBytes) return 0

        val wanted = minOf(bytesToRead.toLong(), totalBytes - position).toInt()
        val scratch = ByteArray(wanted)
        val read = readFully(ByteBuffer.wrap(scratch), PartialFileCache.HEADER_BYTES + position)
        if (read <= 0) return FAILED

        // 長さ 0 で渡ってくるので、書ける長さを与え直してから ByteBuffer として扱う。
        buffer.reinterpret(read.toLong()).asByteBuffer()
            .put(cipher.transform(nonce, position, scratch, read), 0, read)

        cursor.set(position + read)
        return read
    }

    override fun close() {
        runCatching { channel.close() }
    }

    /** 読み切るまで回す。返すのは読めた合計。 */
    private tailrec fun readFully(buffer: ByteBuffer, position: Long, done: Int = 0): Int {
        if (!buffer.hasRemaining()) return done
        val read = channel.read(buffer, position)
        if (read <= 0) return done
        return readFully(buffer, position + read, done + read)
    }

    companion object {

        /**
         * 開く。**中身が無ければ null。**
         *
         * 鍵が変わっていても**ここでは分からない。** 復号は成功したように見え、
         * 出てくるのは雑音になる。鍵の作り直しに気づくのは
         * [CacheKeyStore][com.mixednuts.nutplayer.desktop.data.CacheKeyStore] の仕事で、
         * そこでキャッシュごと捨てる（docs/adr/0069 決定3）。
         */
        fun open(path: Path, cipher: CacheCipher): CachedAudioBytes? = runCatching {
            val channel = FileChannel.open(path, StandardOpenOption.READ)

            val content = channel.size() - PartialFileCache.HEADER_BYTES
            if (content <= 0L) {
                channel.close()
                return null
            }

            val nonce = ByteArray(CacheCipher.NONCE_BYTES)
            val header = channel.read(ByteBuffer.wrap(nonce), 0L)
            if (header != CacheCipher.NONCE_BYTES) {
                channel.close()
                return null
            }

            CachedAudioBytes(channel, cipher, nonce, content)
        }.getOrNull()

        /** 読み出しが失敗したことを C 側へ伝える値。 */
        private const val FAILED = -1
    }
}
