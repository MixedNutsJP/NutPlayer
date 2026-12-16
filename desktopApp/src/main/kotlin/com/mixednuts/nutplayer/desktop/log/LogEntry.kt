package com.mixednuts.nutplayer.desktop.log

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 記録の1件（docs/adr/0082 決定2）。
 *
 * ```
 * yyyy/MM/dd HH:mm:ss.SSS | LEVEL    | 本文
 * ```
 *
 * **ミリ秒まで書く。** docs/adr/0081 の不具合は 0.5 秒のずれが原因だったので、
 * 秒までだと前後関係が潰れる。
 */
data class LogEntry(
    val at: LocalDateTime,
    val level: LogLevel,
    /** 標準でも出すものには付く（docs/adr/0082 決定4）。**無ければ調査用でしか出ない。** */
    val milestone: Milestone?,
    val message: String,
    /**
     * 本文の後ろへ続ける行。**スタックトレースを1行に畳まない**（決定2）。
     *
     * 畳むと `at ...` の並びが1行に潰れて読めなくなる。
     */
    val trailing: List<String> = emptyList(),
) {

    /** 書き出す形。複数行になることがある。 */
    fun format(): List<String> = listOf("${TIMESTAMP.format(at)} | ${level.column}| $message") + trailing

    companion object {

        /** 見本（RoboOperator）に合わせた時刻の形。 */
        val TIMESTAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss.SSS")
    }
}
