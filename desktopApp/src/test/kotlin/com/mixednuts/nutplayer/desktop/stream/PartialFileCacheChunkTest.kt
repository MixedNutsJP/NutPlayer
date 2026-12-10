package com.mixednuts.nutplayer.desktop.stream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.file.Files
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random

/**
 * 暗号化した置き場を、**実際の書かれ方**で往復させる（docs/adr/0069 決定2）。
 *
 * ## なぜ別の試験にするか
 *
 * [PartialFileCacheTest] は**1回で書いて1回で読む**。
 * 実際の経路はそうではない。
 *
 * ```
 * 書く: HTTP の応答が届いた分だけ。1460 バイトのことも 64KB のこともある
 * 読む: デコーダが欲しがった分だけ。書いた切れ目とは一致しない
 * ```
 *
 * **切れ目が一致しないまま往復できるか**が要点。
 * AES-CTR は位置で鍵ストリームを決めるので、
 * 書く側と読む側で位置の数え方がずれると**静かに壊れた値が返る**
 * （例外も失敗値も出ない。デコーダが「尽きた」と言うだけ）。
 */
class PartialFileCacheChunkTest {

    private val cipher = CacheCipher(SecretKeySpec(ByteArray(32) { (it * 5).toByte() }, "AES"))

    /**
     * **これが本番と同じ形。** 届いた分だけ書き、欲しい分だけ読む。
     *
     * 2026-12-11 に「効果を触ると次の曲へ飛ぶ」を追った先で書いた試験。
     */
    @Test
    fun `ばらばらの長さで書いて、別の切れ目で読んでも一致する`() {
        val random = Random(20261211)
        val total = 300_000
        val original = ByteArray(total) { random.nextInt(256).toByte() }

        withCache { cache ->
            // 書く: HTTP が届ける長さはまちまち。**16 の倍数とは限らない。**
            writeInChunks(cache, original, random)

            // 読む: デコーダが欲しがる長さもまちまちで、書いた切れ目と一致しない。
            val restored = readInChunks(cache, total, random)

            assertEquals("読めた長さが足りない", total, restored.size)
            val firstBad = original.indices.firstOrNull { original[it] != restored[it] }
            assertTrue(
                "位置 $firstBad から中身が食い違う（鍵ストリームの位置ずれ）",
                firstBad == null,
            )
        }
    }

    /** 16 で割り切れない長さだけで書く。**ブロック境界をまたぎ続ける最悪の形。** */
    @Test
    fun `16 の倍数でない長さだけで書いても一致する`() {
        val original = ByteArray(50_000) { (it % 251).toByte() }

        withCache { cache ->
            var offset = 0
            while (offset < original.size) {
                // 1460 は TCP の実際の積載量。**わざと 16 で割り切れない値にする。**
                val length = minOf(1_460, original.size - offset)
                cache.write(offset.toLong(), original.copyOfRange(offset, offset + length), length)
                offset += length
            }

            val target = ByteBuffer.allocate(original.size)
            val read = cache.read(0L, target)

            assertEquals(original.size, read)
            assertTrue("中身が食い違う", original.contentEquals(target.array()))
        }
    }

    /** 書いた切れ目をまたいで読む。**1回の読みが複数の書き込みにまたがる。** */
    @Test
    fun `書いた切れ目をまたいで読んでも一致する`() {
        val original = ByteArray(10_000) { (it % 97).toByte() }

        withCache { cache ->
            // 3 つに分けて書く。境界は 16 の倍数にしない。
            cache.write(0L, original.copyOfRange(0, 3_333), 3_333)
            cache.write(3_333L, original.copyOfRange(3_333, 7_777), 4_444)
            cache.write(7_777L, original.copyOfRange(7_777, 10_000), 2_223)

            // 境界をまたぐ位置から読む。
            listOf(0 to 10_000, 3_000 to 1_000, 7_000 to 2_000, 3_333 to 4_444).forEach { (at, length) ->
                val target = ByteBuffer.allocate(length)
                val read = cache.read(at.toLong(), target)

                assertEquals("位置 $at で読めた長さが違う", length, read)
                val expected = original.copyOfRange(at, at + length)
                assertTrue("位置 $at から食い違う", expected.contentEquals(target.array()))
            }
        }
    }

    private fun writeInChunks(cache: PartialFileCache, data: ByteArray, random: Random) {
        var offset = 0
        while (offset < data.size) {
            val length = minOf(random.nextInt(1, 70_000), data.size - offset)
            cache.write(offset.toLong(), data.copyOfRange(offset, offset + length), length)
            offset += length
        }
    }

    private fun readInChunks(cache: PartialFileCache, total: Int, random: Random): ByteArray {
        val restored = ByteArray(total)
        var offset = 0
        while (offset < total) {
            val length = minOf(random.nextInt(1, 40_000), total - offset)
            val target = ByteBuffer.allocate(length)
            val read = cache.read(offset.toLong(), target)
            if (read <= 0) break
            System.arraycopy(target.array(), 0, restored, offset, read)
            offset += read
        }
        return restored.copyOf(offset)
    }

    private fun withCache(block: (PartialFileCache) -> Unit) {
        val directory = Files.createTempDirectory("nutplayer-chunk-test")
        val cache = PartialFileCache(directory.resolve("x.part"), directory.resolve("x"), cipher)
        try {
            block(cache)
        } finally {
            cache.close(0L)
            directory.toFile().deleteRecursively()
        }
    }
}
