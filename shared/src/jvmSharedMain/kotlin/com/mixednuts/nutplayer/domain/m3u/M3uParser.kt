package com.mixednuts.nutplayer.domain.m3u

import javax.inject.Inject

/**
 * M3U を読む。**Android に依存しない**ので端末なしでテストできる。
 *
 * 他アプリが書いた M3U も読めることを前提にする。したがって
 * `#EXTM3U` が無くても、`#EXTINF` が無くても、CRLF でも受ける。
 * **落とすのは URI 行が1つも無いときだけ。**
 */
class M3uParser @Inject constructor() {

    fun parse(text: String): M3uDocument {
        // 行の区切りは CRLF / LF / CR のいずれもあり得る。Windows で作った M3U が混ざる。
        val lines = text.split(LINE_BREAK).map { it.trim() }

        // 直前に読んだ #EXTINF と #NUTPLAYER を、次の URI 行に紐づける。
        // 可変変数を持たないよう畳み込みで書く（docs/06 §1.2）。
        val result = lines.fold(ParseState()) { state, line ->
            when {
                line.isEmpty() -> state
                line.startsWith(EXTINF_PREFIX) -> state.copy(pending = parseExtInf(line))
                line.startsWith(NUTPLAYER_PREFIX) -> state.copy(hint = parseHint(line))
                // 未知のディレクティブは読み飛ばす。#EXTM3U や他アプリの拡張。
                line.startsWith("#") -> state
                else -> ParseState(
                    entries = state.entries + M3uEntry(
                        uri = line,
                        durationSeconds = state.pending?.durationSeconds,
                        displayName = state.pending?.displayName,
                        hint = state.hint,
                    ),
                )
            }
        }
        return M3uDocument(result.entries)
    }

    /** `#EXTINF:284,欅坂46 - ひらがなけやき` */
    private fun parseExtInf(line: String): PendingInfo {
        val body = line.removePrefix(EXTINF_PREFIX)
        val comma = body.indexOf(',')
        if (comma < 0) {
            return PendingInfo(body.trim().toIntOrNull(), null)
        }
        return PendingInfo(
            // 秒は小数のことがある（`-1` は不明を表す慣習）。
            durationSeconds = body.substring(0, comma).trim().toDoubleOrNull()
                ?.takeIf { it >= 0 }
                ?.toInt(),
            displayName = body.substring(comma + 1).trim().ifEmpty { null },
        )
    }

    /** `#NUTPLAYER:id=1,album_id=3f2a1c9e5b7d4a10` */
    private fun parseHint(line: String): NutPlayerHint {
        val fields = line.removePrefix(NUTPLAYER_PREFIX)
            .split(',')
            .mapNotNull { field ->
                val equals = field.indexOf('=')
                if (equals < 0) null else field.substring(0, equals).trim() to
                    field.substring(equals + 1).trim()
            }
            .toMap()

        val trackId = fields[FIELD_ID]?.toLongOrNull()
        val albumId = fields[FIELD_ALBUM_ID]?.ifEmpty { null }
        // どちらも読めなければ手掛かりとして意味がない。
        return if (trackId == null && albumId == null) {
            NutPlayerHint.None
        } else {
            NutPlayerHint.Known(trackId, albumId)
        }
    }

    /** 畳み込みの途中状態。`#EXTINF` と `#NUTPLAYER` は URI 行の手前に来る。 */
    private data class ParseState(
        val entries: List<M3uEntry> = emptyList(),
        val pending: PendingInfo? = null,
        val hint: NutPlayerHint = NutPlayerHint.None,
    )

    private data class PendingInfo(
        val durationSeconds: Int?,
        val displayName: String?,
    )

    private companion object {
        val LINE_BREAK = Regex("\r\n|\n|\r")

        const val EXTINF_PREFIX = "#EXTINF:"
        const val NUTPLAYER_PREFIX = "#NUTPLAYER:"
        const val FIELD_ID = "id"
        const val FIELD_ALBUM_ID = "album_id"
    }
}
