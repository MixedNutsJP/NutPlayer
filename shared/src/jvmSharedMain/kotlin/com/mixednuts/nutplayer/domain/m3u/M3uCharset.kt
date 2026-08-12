package com.mixednuts.nutplayer.domain.m3u

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import javax.inject.Inject

/**
 * M3U の文字コード（docs/08-playlist-and-m3u.md §3）。
 *
 * **書き出しは UTF-8 BOM 付き。** FiiO Music が BOM 無しの `.m3u8` を読まないため
 * （実機で確認済み）。BOM を許容しない読み手はほぼ無いので、付ける側に倒す。
 *
 * **読み込みは BOM → UTF-8 → Shift_JIS の順に試す。**
 * 古い `.m3u` が日本語環境で Shift_JIS のことがある。
 */
class M3uCharset @Inject constructor() {

    /** BOM を付けて UTF-8 で符号化する。 */
    fun encode(text: String): ByteArray = BOM + text.toByteArray(Charsets.UTF_8)

    /**
     * 復号する。
     *
     * **UTF-8 の判定は「厳密に」行う。** 置換文字（U+FFFD）で誤魔化すと、
     * 壊れた文字列のまま照合へ進んで全曲が未解決になる。
     * 不正なバイト列なら例外にして Shift_JIS へ落とす。
     */
    fun decode(bytes: ByteArray): String {
        if (bytes.startsWithBom()) {
            return String(bytes, BOM.size, bytes.size - BOM.size, Charsets.UTF_8)
        }
        return decodeStrictly(bytes, Charsets.UTF_8)
            ?: decodeStrictly(bytes, SHIFT_JIS)
            // どちらでも読めない。UTF-8 の置換文字混じりで返し、
            // 読めた行だけでも照合できるようにする。全部捨てるより情報が残る。
            ?: String(bytes, Charsets.UTF_8)
    }

    private fun decodeStrictly(bytes: ByteArray, charset: Charset): String? = try {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (error: CharacterCodingException) {
        null
    }

    private fun ByteArray.startsWithBom(): Boolean =
        size >= BOM.size && BOM.indices.all { this[it] == BOM[it] }

    private companion object {
        val BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

        /** Android にも JVM にも同梱されている。名前で引くのは実装差を避けるため。 */
        val SHIFT_JIS: Charset = Charset.forName("Shift_JIS")
    }
}
