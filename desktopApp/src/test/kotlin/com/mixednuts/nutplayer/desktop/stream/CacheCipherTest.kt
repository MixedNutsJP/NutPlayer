package com.mixednuts.nutplayer.desktop.stream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.spec.SecretKeySpec

/**
 * キャッシュの暗号（docs/adr/0069 決定2・3）。
 *
 * **音声デバイスもファイルも要らない。** 見たいのは
 * 「どのバイトからでも、前を読まずに復号できるか」の一点。
 * ここが狂うと落ちずに雑音が鳴るので、机上で押さえておく。
 */
class CacheCipherTest {

    private val cipher = CacheCipher(SecretKeySpec(ByteArray(32) { it.toByte() }, "AES"))

    private val nonce = ByteArray(16) { (it * 3).toByte() }

    @Test
    fun `同じ位置へ2回通すと元に戻る`() {
        val plain = sample(1000)

        val sealed = cipher.transform(nonce, 0L, plain, plain.size)
        val opened = cipher.transform(nonce, 0L, sealed, sealed.size)

        assertTrue("往復で元に戻らない", plain.contentEquals(opened))
    }

    @Test
    fun `暗号文は平文と違う`() {
        val plain = sample(256)
        val sealed = cipher.transform(nonce, 0L, plain, plain.size)

        assertFalse("素通ししている", plain.contentEquals(sealed))
        assertEquals("長さが変わっている", plain.size, sealed.size)
    }

    /**
     * **これが本題。** 全体を暗号化したものの一部分を、その位置を指定して
     * 復号したときに、丸ごと復号した結果の同じ部分と一致すること。
     *
     * ブロック境界（16 の倍数）だけでなく、**途中から始まる場合**も見る。
     * 端数の扱いを間違えると、ここだけが崩れる。
     */
    @Test
    fun `途中の位置から単独で復号できる`() {
        val plain = sample(5000)
        val sealed = cipher.transform(nonce, 0L, plain, plain.size)

        val offsets = listOf(0L, 1L, 15L, 16L, 17L, 31L, 1000L, 4095L, 4096L)
        offsets.forEach { offset ->
            val length = minOf(300, plain.size - offset.toInt())
            val slice = sealed.copyOfRange(offset.toInt(), offset.toInt() + length)

            val opened = cipher.transform(nonce, offset, slice, length)
            val expected = plain.copyOfRange(offset.toInt(), offset.toInt() + length)

            assertTrue("位置 $offset から復号できない", expected.contentEquals(opened))
        }
    }

    /**
     * ブロックをまたぐ繰り上がり。
     *
     * nonce の下位が 0xFF で埋まっていると、カウンタを1つ進めるだけで
     * 上の桁へ繰り上がる。**手で書いた繰り上がりはここで落ちる。**
     */
    @Test
    fun `カウンタが繰り上がる位置でも一致する`() {
        val edge = ByteArray(16) { if (it >= 8) 0xFF.toByte() else 0 }
        val plain = sample(200)

        val sealed = cipher.transform(edge, 0L, plain, plain.size)

        // 2ブロック目（offset 16）は、カウンタが 0xFF…FF から繰り上がった先。
        val slice = sealed.copyOfRange(16, 48)
        val opened = cipher.transform(edge, 16L, slice, slice.size)

        assertTrue("繰り上がりで食い違う", plain.copyOfRange(16, 48).contentEquals(opened))
    }

    @Test
    fun `nonce が違えば暗号文も違う`() {
        val plain = sample(128)
        val other = ByteArray(16) { (it + 1).toByte() }

        val a = cipher.transform(nonce, 0L, plain, plain.size)
        val b = cipher.transform(other, 0L, plain, plain.size)

        assertFalse("nonce を変えても同じ暗号文", a.contentEquals(b))
    }

    @Test
    fun `鍵が違えば復号できない`() {
        val plain = sample(128)
        val sealed = cipher.transform(nonce, 0L, plain, plain.size)

        val wrong = CacheCipher(SecretKeySpec(ByteArray(32) { (it + 7).toByte() }, "AES"))
        val opened = wrong.transform(nonce, 0L, sealed, sealed.size)

        // **落ちない。** CTR は復号の失敗を検出しないので、雑音がそのまま返る。
        // 鍵の作り直しに気づく責任は CacheKeyStore 側にある（docs/adr/0069 決定3）。
        assertFalse("別の鍵で復号できてしまった", plain.contentEquals(opened))
    }

    @Test
    fun `新しい nonce は毎回変わる`() {
        val made = List(32) { cipher.newNonce().toList() }

        assertEquals("長さが 16 でない", 16, made.first().size)
        assertEquals("同じ nonce が出た", made.size, made.distinct().size)
    }

    @Test
    fun `長さ 0 でも落ちない`() {
        val opened = cipher.transform(nonce, 100L, ByteArray(0), 0)
        assertEquals(0, opened.size)
    }

    /** 元の配列より短い長さを指定しても、その分だけを扱うこと。 */
    @Test
    fun `指定した長さだけを扱う`() {
        val buffer = sample(1024)

        val sealed = cipher.transform(nonce, 0L, buffer, 100)
        assertEquals(100, sealed.size)

        val opened = cipher.transform(nonce, 0L, sealed, 100)
        assertTrue(buffer.copyOfRange(0, 100).contentEquals(opened))
    }

    @Test
    fun `nonce の長さが違えば拒む`() {
        val tooShort = ByteArray(8)
        val failed = runCatching { cipher.transform(tooShort, 0L, sample(16), 16) }

        assertTrue("短い nonce を受け入れた", failed.isFailure)
    }

    @Test
    fun `離れた位置どうしで鍵ストリームが使い回されない`() {
        val zeros = ByteArray(64)

        val head = cipher.transform(nonce, 0L, zeros, zeros.size)
        val far = cipher.transform(nonce, 1_000_000L, zeros, zeros.size)

        assertNotEquals("同じ鍵ストリームが出た", head.toList(), far.toList())
    }

    private fun sample(size: Int): ByteArray = ByteArray(size) { (it % 251).toByte() }
}
