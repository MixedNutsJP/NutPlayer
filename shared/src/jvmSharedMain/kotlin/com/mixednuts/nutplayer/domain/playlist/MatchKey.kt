package com.mixednuts.nutplayer.domain.playlist

import com.mixednuts.nutplayer.domain.text.TextNormalizer

/**
 * M3U の照合に使う正規化（docs/08-playlist-and-m3u.md §5）。
 *
 * 検索用の [TextNormalizer] を土台にし、**照合のときだけ追加の規則を掛ける**。
 * `TextNormalizer` 自体は変えない。あちらはサーバと同一規則でなければならず、
 * 片方だけ変えると検索が一致しなくなる。
 *
 * 追加規則には実運用の根拠がある。別プロジェクトで、全角「！」と半角「!」、
 * `…` と `...` の違いにより**既存曲を「無い」と誤判定し、
 * NAS から不要な重複ファイルを8曲ぶんコピーした**。
 * 同じライブラリでも、アルバムによって接頭辞の有無や全半角がばらついている。
 *
 * **NFKC は使わない。** `μ's` の μ、`☆`、`≡`、`♰` が別文字に潰れる（docs/adr/0004）。
 * ここで潰すのは**記号だけ**で、文字そのものには触れない。
 */
object MatchKey {

    /** 曲名の照合キー。 */
    fun ofTitle(value: String): String = normalizeForMatching(value)

    /**
     * ファイル名の照合キー。`07 ひらがなけやき.flac` → `ひらがなけやき`。
     *
     * 拡張子を先に落とす。順序が効く場面があり、`01.flac` のように
     * 曲名が数字だけのファイルで、拡張子が残っていると数字を消せない。
     */
    fun ofFileName(fileName: String): String =
        normalizeForMatching(stripTrackNumber(stripExtension(fileName)))

    /** パスの親フォルダ名。`a/b/c.flac` → `b`。階層が無ければ空文字。 */
    fun parentFolderOf(path: String): String =
        path.substringBeforeLast('/', missingDelimiterValue = "").substringAfterLast('/')

    fun fileNameOf(path: String): String = path.substringAfterLast('/')

    /**
     * `TextNormalizer` は全角の**英数字だけ**を半角化する。
     * `！` `？` `（）` のような記号は対象外なので、照合ではここで潰す。
     */
    private fun normalizeForMatching(value: String): String =
        TextNormalizer.normalize(foldSymbols(value)).trim()

    private fun foldSymbols(value: String): String = buildString(value.length) {
        value.forEach { char ->
            when {
                // 1文字が3文字になるので map では書けない。
                char == ELLIPSIS -> append("...")
                char in TILDES -> append('~')
                else -> append(FULLWIDTH_SYMBOLS[char] ?: char)
            }
        }
    }

    private fun stripExtension(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        // 先頭のドットは拡張子ではない（`.hidden`）。
        return if (dot > 0) fileName.substring(0, dot) else fileName
    }

    /** `01 `, `01-`, `002-`, `014_` などの接頭辞。3桁までを見る。 */
    private fun stripTrackNumber(value: String): String =
        TRACK_NUMBER_PREFIX.replace(value, "")

    private val TRACK_NUMBER_PREFIX = Regex("""^\s*\d{1,3}\s*[-_.\s]\s*""")

    private const val ELLIPSIS = '…'

    /**
     * `～`(U+FF5E) `〜`(U+301C) `⁓`(U+2053) `∼`(U+223C)。
     * **U+301C は NFKC でも変換されない**ので手で潰す。
     * ここで `~` に寄せると [TextNormalizer] が `～` に統一するので、結果は1つに定まる。
     */
    private val TILDES = charArrayOf('～', '〜', '⁓', '∼')

    /** 全角記号 → 半角。**英数字は [TextNormalizer] が担うのでここには入れない。** */
    private val FULLWIDTH_SYMBOLS: Map<Char, Char> = mapOf(
        '！' to '!', '？' to '?', '＃' to '#', '＄' to '$', '％' to '%',
        '＆' to '&', '＊' to '*', '＋' to '+', '，' to ',', '．' to '.',
        '／' to '/', '：' to ':', '；' to ';', '＝' to '=', '＠' to '@',
        '（' to '(', '）' to ')', '［' to '[', '］' to ']', '｛' to '{', '｝' to '}',
        '＜' to '<', '＞' to '>', '＿' to '_', '｜' to '|', '＇' to '\'', '＂' to '"',
    )
}
