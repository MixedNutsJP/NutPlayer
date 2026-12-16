package com.mixednuts.nutplayer.desktop.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.io.path.name

/**
 * ログの置き場と、残す期間（docs/adr/0082 決定3・docs/adr/0085 決定1〜3）。
 *
 * **`%LOCALAPPDATA%` は触らない。** 一時フォルダで確かめる。
 */
class LogFilesTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun filesOf(keepDays: Long = LogFiles.KEEP_DAYS) =
        LogFiles(folder.root.toPath(), keepDays)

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

    /** **辞書順が時刻順。** これが崩れると古いものを選べない。 */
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

    // ---- 残す期間（docs/adr/0085 決定1・2） --------------------------------

    /** **本数では切らない。** 同じ日に何本作っても、その日のものは全部残る。 */
    @Test
    fun `同じ日に何回起動しても消えない`() {
        val files = filesOf(keepDays = 30)
        (1..10).forEach { n -> files.create(LocalDateTime.of(2026, 12, 16, 10, n, 0)) }

        assertEquals(10, files.newestFirst().size)
    }

    /** **今日を含めて 30 日。** 30 日目は残り、31 日目から消える。 */
    @Test
    fun `今日を含めて三十日ぶん残る`() {
        val files = filesOf(keepDays = 30)
        val thirtiethDay = LocalDateTime.of(2026, 11, 17, 10, 0, 0)
        val thirtyFirstDay = LocalDateTime.of(2026, 11, 16, 10, 0, 0)
        files.create(thirtiethDay)
        files.create(thirtyFirstDay)

        files.create(LocalDateTime.of(2026, 12, 16, 10, 0, 0))

        assertEquals(
            listOf("20261216_100000.log", "20261117_100000.log"),
            files.newestFirst().map { it.name },
        )
    }

    @Test
    fun `期間より古いものは消える`() {
        val files = filesOf(keepDays = 3)
        files.create(LocalDateTime.of(2026, 12, 10, 10, 0, 0))
        files.create(LocalDateTime.of(2026, 12, 15, 10, 0, 0))

        files.create(LocalDateTime.of(2026, 12, 16, 10, 0, 0))

        assertEquals(
            listOf("20261216_100000.log", "20261215_100000.log"),
            files.newestFirst().map { it.name },
        )
    }

    /** いま作った分は当然残る。**作ってから消す**（決定1）。 */
    @Test
    fun `いま作った分は消えない`() {
        val files = filesOf(keepDays = 1)
        files.create(LocalDateTime.of(2026, 12, 1, 10, 0, 0))

        val latest = files.create(LocalDateTime.of(2026, 12, 16, 10, 0, 0))

        assertEquals(listOf(latest.name), files.newestFirst().map { it.name })
    }

    @Test
    fun `既定は三十日`() {
        assertEquals(30L, LogFiles.KEEP_DAYS)
    }

    // ---- 日付の読み取り（docs/adr/0085 決定3） ----------------------------

    @Test
    fun `名前の先頭八文字を起動日として読む`() {
        val path = folder.root.toPath().resolve("20261216_210412.log")

        assertEquals(LocalDate.of(2026, 12, 16), LogFiles.startedOn(path))
    }

    @Test
    fun `日付として読めない名前は null`() {
        assertNull(LogFiles.startedOn(folder.root.toPath().resolve("メモ.log")))
        assertNull(LogFiles.startedOn(folder.root.toPath().resolve("2026ab16_210412.log")))
        assertNull(LogFiles.startedOn(folder.root.toPath().resolve("短い.log")))
    }

    /** **こちらが作ったと確信できるものだけ消す**（決定3）。 */
    @Test
    fun `日付として読めない名前の log は古くても消さない`() {
        folder.newFile("利用者のメモ.log")
        val files = filesOf(keepDays = 1)

        files.create(LocalDateTime.of(2026, 12, 16, 10, 0, 0))

        assertTrue(java.nio.file.Files.exists(folder.root.toPath().resolve("利用者のメモ.log")))
    }

    /** 同じ秒に2回始まっても**前のログを上書きしない。** */
    @Test
    fun `同じ秒に作っても名前がぶつからない`() {
        val files = filesOf()
        val at = LocalDateTime.of(2026, 12, 16, 21, 4, 12)

        val first = files.create(at)
        val second = files.create(at)

        assertEquals("20261216_210412.log", first.name)
        assertEquals("20261216_210412_1.log", second.name)
    }

    /** 名前をずらした分も**日付は読めるので、期間で消える。** */
    @Test
    fun `名前をずらした分も期間で消える`() {
        val files = filesOf(keepDays = 2)
        val old = LocalDateTime.of(2026, 12, 1, 10, 0, 0)
        files.create(old)
        files.create(old)

        files.create(LocalDateTime.of(2026, 12, 16, 10, 0, 0))

        assertEquals(listOf("20261216_100000.log"), files.newestFirst().map { it.name })
    }

    /** 置き場に関係ないファイルが混ざっていても消さない。 */
    @Test
    fun `log 以外のファイルは数えも消しもしない`() {
        folder.newFile("メモ.txt")
        val files = filesOf(keepDays = 1)
        files.create(LocalDateTime.of(2026, 12, 16, 21, 4, 12))

        assertEquals(listOf("20261216_210412.log"), files.newestFirst().map { it.name })
        assertTrue(java.nio.file.Files.exists(folder.root.toPath().resolve("メモ.txt")))
    }
}
