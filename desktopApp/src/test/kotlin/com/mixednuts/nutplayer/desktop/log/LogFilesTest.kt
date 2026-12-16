package com.mixednuts.nutplayer.desktop.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDateTime
import kotlin.io.path.name

/**
 * 置き場と世代（docs/adr/0082 決定3）。
 *
 * **`%LOCALAPPDATA%` は触らない。** 一時フォルダで確かめる。
 */
class LogFilesTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun filesOf(keep: Int = LogFiles.KEEP) = LogFiles(folder.root.toPath(), keep)

    @Test
    fun `名前は年月日と時分秒`() {
        val path = filesOf().create(LocalDateTime.of(2026, 12, 16, 21, 4, 12))

        assertEquals("20261216_210412.log", path.name)
    }

    @Test
    fun `置き場が無ければ作る`() {
        val nested = folder.root.toPath().resolve("logs")

        val path = LogFiles(nested).create(LocalDateTime.of(2026, 12, 16, 21, 4, 12))

        assertTrue(java.nio.file.Files.exists(path))
    }

    /** **辞書順が時刻順。** これが崩れると世代の管理が狂う。 */
    @Test
    fun `名前の辞書順が時刻順になる`() {
        val files = filesOf()
        val older = files.create(LocalDateTime.of(2026, 12, 15, 23, 59, 59))
        val newer = files.create(LocalDateTime.of(2026, 12, 16, 0, 0, 0))

        assertTrue(older.name < newer.name)
    }

    @Test
    fun `新しい順に並べて返す`() {
        val files = filesOf()
        files.create(LocalDateTime.of(2026, 12, 14, 10, 0, 0))
        files.create(LocalDateTime.of(2026, 12, 16, 10, 0, 0))
        files.create(LocalDateTime.of(2026, 12, 15, 10, 0, 0))

        assertEquals(
            listOf("20261216_100000.log", "20261215_100000.log", "20261214_100000.log"),
            files.newestFirst().map { it.name },
        )
    }

    /** いま作った分も 5 本のうちの1本に数える（決定3）。 */
    @Test
    fun `世代を超えたら古いものから消える`() {
        val files = filesOf(keep = 3)
        (1..5).forEach { day -> files.create(LocalDateTime.of(2026, 12, day, 10, 0, 0)) }

        assertEquals(
            listOf("20261205_100000.log", "20261204_100000.log", "20261203_100000.log"),
            files.newestFirst().map { it.name },
        )
    }

    @Test
    fun `既定は5本`() {
        assertEquals(5, LogFiles.KEEP)
    }

    /** 同じ秒に2回始まっても**前の記録を上書きしない。** */
    @Test
    fun `同じ秒に作っても名前がぶつからない`() {
        val files = filesOf()
        val at = LocalDateTime.of(2026, 12, 16, 21, 4, 12)

        val first = files.create(at)
        val second = files.create(at)

        assertEquals("20261216_210412.log", first.name)
        assertEquals("20261216_210412_1.log", second.name)
    }

    /** 置き場に関係ないファイルが混ざっていても消さない。 */
    @Test
    fun `log 以外のファイルは数えも消しもしない`() {
        folder.newFile("メモ.txt")
        val files = filesOf(keep = 1)
        files.create(LocalDateTime.of(2026, 12, 16, 21, 4, 12))

        assertEquals(listOf("20261216_210412.log"), files.newestFirst().map { it.name })
        assertTrue(java.nio.file.Files.exists(folder.root.toPath().resolve("メモ.txt")))
    }
}
