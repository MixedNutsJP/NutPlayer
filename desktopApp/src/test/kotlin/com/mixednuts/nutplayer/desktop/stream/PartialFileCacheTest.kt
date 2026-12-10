package com.mixednuts.nutplayer.desktop.stream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import javax.crypto.spec.SecretKeySpec
import kotlin.io.path.fileSize
import kotlin.io.path.readBytes

/**
 * 置き場の読み書き（docs/adr/0043、docs/adr/0069 決定2・3）。
 *
 * **音声デバイスは要らない**が、ファイルは実際に作る。見たいのは2つ。
 *
 * 1. **中身の位置とファイル上の位置がずれていないか。** 先頭に nonce を
 *    置いたので 16 バイトずれる。混ぜると穴の在り処がずれ、**雑音になる**（落ちない）
 * 2. **本当に暗号化されているか。** ディスクに平文が残っていたら意味が無い
 */
class PartialFileCacheTest {

    private val cipher = CacheCipher(SecretKeySpec(ByteArray(32) { it.toByte() }, "AES"))

    @Test
    fun `書いたものがそのまま読める`() = withCache { cache, _, _ ->
        val data = sample(3000)
        cache.write(0L, data, data.size)

        val target = ByteBuffer.allocate(data.size)
        val read = cache.read(0L, target)

        assertEquals(data.size, read)
        assertTrue("往復で食い違う", data.contentEquals(target.array()))
    }

    /**
     * **穴を空けて書く。** 落とし手がシークに追随すると、こうなる。
     * 位置の計算を間違えると、ここで別の場所を読む。
     */
    @Test
    fun `飛ばして書いても、書いた区間はそのまま読める`() = withCache { cache, _, _ ->
        val head = sample(500)
        val tail = sample(500).map { (it + 1).toByte() }.toByteArray()

        cache.write(0L, head, head.size)
        cache.write(10_000L, tail, tail.size)

        assertEquals("穴の先が読めてしまう", 0, cache.read(5_000L, ByteBuffer.allocate(100)))

        val target = ByteBuffer.allocate(tail.size)
        assertEquals(tail.size, cache.read(10_000L, target))
        assertTrue("飛ばした先が食い違う", tail.contentEquals(target.array()))
    }

    /** ブロックの途中から読んでも合うこと。16 の倍数でない位置を狙う。 */
    @Test
    fun `ブロック境界でない位置から読める`() = withCache { cache, _, _ ->
        val data = sample(4096)
        cache.write(0L, data, data.size)

        listOf(1, 15, 17, 33, 1001).forEach { offset ->
            val length = 200
            val target = ByteBuffer.allocate(length)
            assertEquals(length, cache.read(offset.toLong(), target))

            val expected = data.copyOfRange(offset, offset + length)
            assertTrue("位置 $offset が食い違う", expected.contentEquals(target.array()))
        }
    }

    @Test
    fun `ディスクには平文が残らない`() = withCache { cache, partial, _ ->
        // 探しやすいよう、まず現れない並びを書く。
        val marker = "NUTPLAYER-PLAINTEXT-MARKER".toByteArray(Charsets.US_ASCII)
        val data = ByteArray(2048) { 0 }.also { marker.copyInto(it, 512) }

        cache.write(0L, data, data.size)

        val onDisk = partial.readBytes()
        assertFalse("平文がそのまま置かれている", indexOf(onDisk, marker) >= 0)

        /*
         * **ゼロで埋めた部分が暗号文でもゼロのまま、ということが無いように。**
         * 鍵ストリームと XOR しているなら、0 の並びは鍵ストリームそのものになる。
         */
        val body = onDisk.copyOfRange(PartialFileCache.HEADER_BYTES.toInt(), onDisk.size)
        assertTrue("暗号化されていない（ゼロのまま）", body.any { it != 0.toByte() })
    }

    @Test
    fun `先頭に nonce が入り、その分だけ大きくなる`() = withCache { cache, partial, _ ->
        val data = sample(1000)
        cache.write(0L, data, data.size)

        assertEquals(
            "ファイルの大きさが nonce のぶん合わない",
            PartialFileCache.HEADER_BYTES + data.size,
            partial.fileSize(),
        )
    }

    /** 揃えば本ファイルへ昇格し、[CachedAudioBytes] が読めること。 */
    @Test
    fun `揃うと昇格し、揃ったものを読み直せる`() {
        val directory = Files.createTempDirectory("nutplayer-cache-test")
        val partial = directory.resolve("1.part")
        val complete = directory.resolve("1")

        val data = sample(8192)

        val cache = PartialFileCache(partial, complete, cipher)
        cache.write(0L, data, data.size)
        cache.close(data.size.toLong())

        assertFalse("落としかけが残っている", Files.exists(partial))
        assertTrue("昇格していない", Files.exists(complete))

        val bytes = CachedAudioBytes.open(complete, cipher)
        assertTrue("揃ったものを開けない", bytes != null)

        requireNotNull(bytes).use {
            assertEquals("大きさが中身と合わない", data.size.toLong(), it.totalBytes)
        }

        directory.toFile().deleteRecursively()
    }

    @Test
    fun `揃っていなければ昇格しない`() {
        val directory = Files.createTempDirectory("nutplayer-cache-test")
        val partial = directory.resolve("2.part")
        val complete = directory.resolve("2")

        val cache = PartialFileCache(partial, complete, cipher)
        cache.write(0L, sample(100), 100)
        // 全体は 500 バイトあることにする。穴が残っている。
        cache.close(500L)

        assertFalse("穴があるのに昇格した", Files.exists(complete))

        directory.toFile().deleteRecursively()
    }

    private fun withCache(block: (PartialFileCache, Path, Path) -> Unit) {
        val directory = Files.createTempDirectory("nutplayer-cache-test")
        val partial = directory.resolve("track.part")
        val complete = directory.resolve("track")

        val cache = PartialFileCache(partial, complete, cipher)
        try {
            block(cache, partial, complete)
        } finally {
            // 揃っていないので昇格しない。チャンネルを閉じるために呼ぶ。
            cache.close(0L)
            directory.toFile().deleteRecursively()
        }
    }

    private fun indexOf(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || needle.size > haystack.size) return -1
        return (0..haystack.size - needle.size).firstOrNull { start ->
            needle.indices.all { haystack[start + it] == needle[it] }
        } ?: -1
    }

    private fun sample(size: Int): ByteArray = ByteArray(size) { (it % 251).toByte() }
}
