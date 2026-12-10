package com.mixednuts.nutplayer.tag

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CharsetDecoder
import java.nio.charset.CodingErrorAction

/**
 * タグのバイト列を文字列にする（docs/adr/0070 決定7）。
 *
 * ## なぜ `String(bytes, UTF_8)` で済まないか
 *
 * `tools/nas_lib.py` に**手書きの生 VORBIS_COMMENT パーサがある。**
 * コメントにこう書いてある。
 *
 * > mutagen silently replaces undecodable bytes with U+FFFD, which destroys the
 * > original CP932 content, so recovery has to go through the raw block.
 *
 * **このプロジェクトは一度踏んでいる。** UTF-8 のフィールドに CP932 の
 * バイト列が入った曲があり、ライブラリに任せると U+FFFD で潰れた。
 * `String(bytes, UTF_8)` も**黙って U+FFFD に置き換える**ので、同じことが起きる。
 *
 * そこで**厳密に復号し、落ちたら CP932 として読み直す。**
 *
 * ## 順序を変えないこと
 *
 * **必ず UTF-8 を先に試す。** CP932 を先にすると、
 * **ほとんどの UTF-8 がもっともらしい CP932 として読めてしまい**、
 * 日本語が化けたまま通る（落ちないので気づけない）。
 */
object TagText {

    /**
     * UTF-8 として厳密に読む。**落ちたら CP932。** どちらも駄目なら null。
     *
     * 終端の NUL 以降は切る。ID3 も Vorbis も固定長の器に短い文字列を
     * 入れることがあり、そのまま読むと末尾に NUL が並ぶ。
     */
    fun decode(bytes: ByteArray): String? =
        decodeWith(bytes, Charsets.UTF_8) ?: decodeWith(bytes, CP932)

    /**
     * 文字コードが**分かっている**とき（ID3v2 は何で書いたかを自分で宣言する）。
     *
     * 宣言どおりに読めなければ [decode] へ落とす。
     * **宣言を信じ切らない。** 書いた道具が嘘をついていることがある。
     */
    fun decode(bytes: ByteArray, declared: Charset): String? =
        decodeWith(bytes, declared) ?: decode(bytes)

    private fun decodeWith(bytes: ByteArray, charset: Charset): String? {
        if (bytes.isEmpty()) return ""

        val decoder: CharsetDecoder = charset.newDecoder()
            // **置き換えない。** 読めないことを知りたいので、例外にする。
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)

        return runCatching { decoder.decode(ByteBuffer.wrap(bytes)).toString() }
            .getOrNull()
            ?.substringBefore(NUL)
    }

    /**
     * 終端の印（U+0000）。固定長の器に短い文字列を入れると、後ろにこれが並ぶ。
     *
     * **文字リテラルで書かない。** ソースに生の NUL バイトが混ざると、
     * テキストとして扱えないファイルになる（2026-12-10 に一度やった）。
     */
    private val NUL: Char = Char.MIN_VALUE

    /**
     * CP932（Windows の日本語）。
     *
     * **`Shift_JIS` ではなく `windows-31j` を使う。** 前者だと
     * 丸数字やローマ数字（①・Ⅳ）といった機種依存文字が読めず、
     * **同人・特典 CD のタグで実際に出てくる。**
     */
    private val CP932: Charset = Charset.forName("windows-31j")
}
