package com.mixednuts.nutplayer.desktop.log

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

/**
 * 行の形（docs/adr/0082 決定2）。
 *
 * **見本（RoboOperator の記録）と同じ組み立てにする。**
 * 並べて読むことがあるので、桁がずれると目が滑る。
 */
class LogEntryTest {

    private val at = LocalDateTime.of(2026, 12, 16, 21, 4, 12, 118_000_000)

    @Test
    fun `時刻とレベルと本文を縦棒で区切る`() {
        val entry = LogEntry(at, LogLevel.INFO, milestone = Milestone.STARTUP, message = "起動しました。")

        assertEquals(
            listOf("2026/12/16 21:04:12.118 | INFO    | 起動しました。"),
            entry.format(),
        )
    }

    /** **ミリ秒まで出す。** docs/adr/0081 は 0.5 秒のずれが原因だった。 */
    @Test
    fun `時刻はミリ秒まで出る`() {
        val entry = LogEntry(at, LogLevel.DEBUG, milestone = null, message = "x")

        assertEquals("2026/12/16 21:04:12.118 | DEBUG   | x", entry.format().single())
    }

    /** 本文の開始位置が揃うこと。**4段とも同じ桁で始まる。** */
    @Test
    fun `どのレベルでも本文の開始位置が揃う`() {
        val starts = LogLevel.entries.map { level ->
            LogEntry(at, level, milestone = null, message = "本文").format().single().indexOf("本文")
        }

        assertEquals(listOf(starts.first()), starts.distinct())
    }

    @Test
    fun `レベルの欄は8桁`() {
        assertEquals("ERROR   ", LogLevel.ERROR.column)
        assertEquals("WARN    ", LogLevel.WARN.column)
        assertEquals("INFO    ", LogLevel.INFO.column)
        assertEquals("DEBUG   ", LogLevel.DEBUG.column)
    }

    /** **スタックトレースを1行に畳まない**（決定2）。畳むと `at …` の並びが潰れる。 */
    @Test
    fun `続きの行は本文の後ろへ並ぶ`() {
        val entry = LogEntry(
            at,
            LogLevel.ERROR,
            milestone = null,
            message = "落ちた",
            trailing = listOf("java.lang.IllegalStateException: だめ", "\tat Foo.bar(Foo.kt:1)"),
        )

        assertEquals(
            listOf(
                "2026/12/16 21:04:12.118 | ERROR   | 落ちた",
                "java.lang.IllegalStateException: だめ",
                "\tat Foo.bar(Foo.kt:1)",
            ),
            entry.format(),
        )
    }
}
