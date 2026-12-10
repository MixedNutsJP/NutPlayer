package com.mixednuts.nutplayer.tag

/**
 * VORBIS_COMMENT の解析（docs/adr/0070 決定6）。
 *
 * ```
 * [4] vendor の長さ（リトルエンディアン）
 * [n] vendor 文字列
 * [4] 項目数
 *   [4] 項目の長さ
 *   [n] "KEY=value"
 *   …
 * ```
 *
 * **FLAC 専用ではない。** Ogg Vorbis と Opus も中身はこの形なので、
 * 形式を足すときは**容れ物を剥がしてここへ渡すだけ**で済む
 * （docs/adr/0070 決定6 の表）。
 *
 * ## 長さは信じるが、はみ出させない
 *
 * 長さの欄は**ファイルが自己申告する値**で、壊れたファイルでは
 * 平気で中身より大きい値が入っている。そのまま使うと配列の外を読む。
 * **毎回残りと突き合わせる。**
 */
object VorbisComment {

    /**
     * 解析する。**鍵は小文字に畳む。**
     *
     * 同じ鍵が複数回現れたら**最初のものを採る。** VORBIS_COMMENT は
     * 多値を許す仕様だが（ARTIST を2行書くなど）、`Track` は1つしか持てない。
     * 連結すると「A, B」という実在しない名前ができるので、先頭を選ぶ。
     */
    fun parse(data: ByteArray): Map<String, String> {
        val vendorLength = readUInt32(data, 0) ?: return emptyMap()
        val afterVendor = 4L + vendorLength
        val count = readUInt32(data, afterVendor) ?: return emptyMap()

        return collect(
            data = data,
            offset = afterVendor + 4L,
            remaining = count,
            into = LinkedHashMap(),
        )
    }

    /** **状態を引数で持ち回る**（docs/06-coding-standards.md §1.2）。 */
    private tailrec fun collect(
        data: ByteArray,
        offset: Long,
        remaining: Long,
        into: LinkedHashMap<String, String>,
    ): Map<String, String> {
        if (remaining <= 0L) return into

        val length = readUInt32(data, offset) ?: return into
        val start = offset + 4L
        if (start + length > data.size) return into

        val entry = data.copyOfRange(start.toInt(), (start + length).toInt())
        val separator = entry.indexOf(EQUALS)
        if (separator > 0) {
            // 鍵は ASCII と決まっている。値だけ文字コードを疑う（TagText）。
            val key = String(entry, 0, separator, Charsets.US_ASCII).lowercase()
            val value = TagText.decode(entry.copyOfRange(separator + 1, entry.size))
            // **最初のものを残す。** putIfAbsent 相当。
            if (value != null && !into.containsKey(key)) into[key] = value
        }

        return collect(data, start + length, remaining - 1L, into)
    }

    /**
     * リトルエンディアンの 32bit を**符号なしで**読む。
     *
     * `Int` で受けると 2GB 超の長さが負になり、範囲の判定をすり抜ける。
     * 実際にそんな長さは来ないが、**壊れたファイルは何でも書いてくる。**
     */
    private fun readUInt32(data: ByteArray, offset: Long): Long? {
        if (offset < 0L || offset + 4L > data.size) return null
        val at = offset.toInt()
        return (data[at].toLong() and 0xFF) or
            ((data[at + 1].toLong() and 0xFF) shl 8) or
            ((data[at + 2].toLong() and 0xFF) shl 16) or
            ((data[at + 3].toLong() and 0xFF) shl 24)
    }

    private fun ByteArray.indexOf(target: Byte): Int = indices.firstOrNull { this[it] == target } ?: -1

    private const val EQUALS: Byte = 0x3D // '='
}
