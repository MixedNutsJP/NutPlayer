package com.mixednuts.nutplayer.domain.text

import java.text.Normalizer

/**
 * 検索とソートのための表記正規化。
 *
 * サーバ側 (tools/nas_lib.py の normalize_text) と**同一の規則**でなければならない。
 * 片方だけ変えると検索が一致しなくなるため、変更時は両方を同時に直すこと。
 *
 * NFKC を使ってはならない。実ライブラリに含まれる `μ's` の μ、`☆`、`≡`、`♰` が
 * 別文字に潰れ、アーティスト名が壊れる（docs/adr/0004）。
 */
object TextNormalizer {

    private const val FULLWIDTH_TO_HALFWIDTH_OFFSET = 0xFEE0

    private const val IDEOGRAPHIC_SPACE = '　'
    private const val FULLWIDTH_HYPHEN_MINUS = '－'
    private const val WAVE_DASH = '〜'
    private const val ASCII_TILDE = '~'
    private const val FULLWIDTH_TILDE = '～'

    fun normalize(value: String): String {
        if (value.isEmpty()) return value
        val composed = Normalizer.normalize(value, Normalizer.Form.NFC)
        val builder = StringBuilder(composed.length)
        for (char in composed) {
            builder.append(convert(char))
        }
        return builder.toString().lowercase()
    }

    private fun convert(char: Char): Char = when {
        isFullwidthDigit(char) || isFullwidthUpper(char) || isFullwidthLower(char) ->
            char - FULLWIDTH_TO_HALFWIDTH_OFFSET
        char == IDEOGRAPHIC_SPACE -> ' '
        char == FULLWIDTH_HYPHEN_MINUS -> '-'
        char == ASCII_TILDE || char == WAVE_DASH -> FULLWIDTH_TILDE
        else -> char
    }

    private fun isFullwidthDigit(char: Char): Boolean = char in '０'..'９'

    private fun isFullwidthUpper(char: Char): Boolean = char in 'Ａ'..'Ｚ'

    private fun isFullwidthLower(char: Char): Boolean = char in 'ａ'..'ｚ'
}
