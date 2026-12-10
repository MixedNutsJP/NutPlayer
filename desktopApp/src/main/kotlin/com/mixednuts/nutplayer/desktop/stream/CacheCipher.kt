package com.mixednuts.nutplayer.desktop.stream

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.IvParameterSpec

/**
 * 音声キャッシュの暗号（docs/adr/0069 決定2・3）。
 *
 * **AES-256-CTR を選んだのは、キャッシュが穴あきのランダムアクセスだから**
 * （[PartialFileCache]）。CTR は鍵ストリームの位置をカウンタで指せるので、
 * **どのバイトからでも、前を読まずに復号できる。**
 * CBC のような連鎖する方式だと、途中から読むために先頭から回す羽目になる。
 *
 * 暗号化と復号は同じ操作（鍵ストリームとの XOR）なので、[transform] 1本でよい。
 *
 * ## 守れる範囲
 *
 * 鍵は端末ごとの乱数で、DPAPI で保護して置く（[CacheKeyStore][com.mixednuts.nutplayer.desktop.data.CacheKeyStore]）。
 * **方式の秘匿には頼っていない**ので、ソースが公開されていても強度は変わらない。
 * ただし**鍵を持つのはアプリ**なので、**本人からは守れない**（docs/adr/0069 決定5）。
 */
class CacheCipher(private val secret: SecretKey) {

    /**
     * `Cipher` はスレッド安全ではない。**落とし手と読み手が別スレッド**
     * （[RemoteAudioBytes] の downloader と デコードスレッド）なので、
     * スレッドごとに1つ持つ。
     *
     * 毎回 `getInstance` を呼ぶと提供者の探索が走る。`init` は安いので使い回す。
     */
    private val ciphers = ThreadLocal.withInitial { Cipher.getInstance(TRANSFORMATION) }

    private val random = SecureRandom()

    /**
     * ファイルごとの nonce を作る。
     *
     * **ファイルごとに必ず新しく作ること。** 同じ鍵と同じカウンタで別の平文を
     * 暗号化すると、**両方の平文が XOR から復元できる。**
     * CTR の最も危険な壊れ方で、しかも何の警告も出ない。
     */
    fun newNonce(): ByteArray = ByteArray(NONCE_BYTES).also(random::nextBytes)

    /**
     * [source] の先頭 [length] バイトを、**平文の [offset] 位置にあるものとして**変換する。
     *
     * 暗号化でも復号でも同じものを呼ぶ。返すのは新しい配列（長さ [length]）。
     *
     * [offset] はキャッシュファイル上の位置ではなく**中身の位置**。
     * 先頭に置いた nonce のぶんは呼び出し側が足す（[PartialFileCache]）。
     */
    fun transform(nonce: ByteArray, offset: Long, source: ByteArray, length: Int): ByteArray {
        require(nonce.size == NONCE_BYTES) { "nonce は $NONCE_BYTES バイト" }

        /*
         * **ブロックの途中から始まることがある。**
         * CTR はブロック単位で鍵ストリームを作るので、位置を合わせるために
         * 手前の端数ぶんを捨て札として一緒に通す。
         */
        val skip = (offset % BLOCK_BYTES).toInt()
        val cipher = ciphers.get()
        cipher.init(Cipher.ENCRYPT_MODE, secret, IvParameterSpec(counterFor(nonce, offset / BLOCK_BYTES)))

        val padded = ByteArray(skip + length)
        System.arraycopy(source, 0, padded, skip, length)

        // CTR は長さを変えないので、doFinal は入力と同じ長さを返す。
        return cipher.doFinal(padded).copyOfRange(skip, skip + length)
    }

    /**
     * nonce を 128bit の整数とみなして [blockIndex] を足したもの。
     *
     * **これが CTR のカウンタブロックになる。** `BigInteger` を使わないのは、
     * 読み出し1回ごとに呼ばれるため。
     */
    private fun counterFor(nonce: ByteArray, blockIndex: Long): ByteArray =
        nonce.copyOf().also { addInto(it, it.size - 1, blockIndex) }

    /**
     * [counter] の [index] バイト目へ [addend] を足し、繰り上がりを上の桁へ送る。
     *
     * **ビッグエンディアンで数える**（末尾が最下位）。`var` を使わないため再帰で書く
     * （docs/06-coding-standards.md §1.2）。
     */
    private tailrec fun addInto(counter: ByteArray, index: Int, addend: Long) {
        if (addend == 0L || index < 0) return
        val sum = (counter[index].toLong() and BYTE_MASK) + (addend and BYTE_MASK)
        counter[index] = sum.toByte()
        addInto(counter, index - 1, (addend ushr BYTE_BITS) + (sum ushr BYTE_BITS))
    }

    companion object {

        /** AES のブロック長。カウンタブロックもこの長さ。 */
        const val BLOCK_BYTES = 16

        /** ファイルの先頭に置く nonce の長さ。**カウンタブロックと同じ長さにする。** */
        const val NONCE_BYTES = 16

        private const val TRANSFORMATION = "AES/CTR/NoPadding"

        private const val BYTE_MASK = 0xFFL
        private const val BYTE_BITS = 8
    }
}
