package com.mixednuts.nutplayer.desktop.log

import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.name

/**
 * ログの置き場と、残す期間（docs/adr/0082 決定3・docs/adr/0085 決定1）。
 *
 * ```
 * %LOCALAPPDATA%\NutPlayer\logs\
 * ├ 20261216_210412.log      ← いま書いているもの
 * ├ 20261215_193055.log
 * └ …（**今日を含めて [keepDays] 日ぶん**。それより古いものは消す）
 * ```
 *
 * **名前に時刻を入れる**（見本に倣う）。`.1.log` → `.2.log` と繰り下げる方式は採らない。
 * 起動のたびに全部を改名することになり、**1本でも掴まれていると途中で失敗して穴が空く。**
 * 時刻の名前なら**辞書順が時刻順**なので、古いものを消すだけで済む。
 *
 * **1起動1本。** サイズでは切らない。切ると1つの起動が複数ファイルに割れ、
 * 「この症状が出た起動」を切り出せなくなる。
 *
 * **残す基準は本数ではなく日数**（docs/adr/0085 決定1）。本数で切ると、
 * 残る期間が使い方に左右される（1日に何度も起動する日は半日も残らない）。
 * 不具合の連絡は「先週こうなった」という形で来るので、**期間で切る。**
 */
class LogFiles(
    private val directory: Path,
    private val keepDays: Long = KEEP_DAYS,
) {

    /**
     * 新しい1本を作る。
     *
     * **作ってから古いものを消す**ので、いま作った分も当然 [keepDays] 日のうちに入る。
     * **消すのは起動時。** 終了時にやると**落ちたときに走らない。**
     */
    fun create(at: LocalDateTime): Path {
        directory.createDirectories()
        val path = vacantPath(NAME.format(at), attempt = 0)
        Files.createFile(path)
        prune(at.toLocalDate())
        return path
    }

    /** 新しい順。**辞書順が時刻順**なので並べ替えは名前でよい。 */
    fun newestFirst(): List<Path> =
        runCatching {
            Files.list(directory).use { stream ->
                stream.filter { it.name.endsWith(SUFFIX) }
                    .sorted(compareByDescending { it.name })
                    .toList()
            }
        }.getOrDefault(emptyList())

    /**
     * [today] から数えて [keepDays] 日より前のものを消す。**今日を含めて数える。**
     *
     * **日付はファイル名から取る。更新時刻は見ない**（docs/adr/0085 決定3）。
     * 置き場ごとコピーしたり zip にして送り返すと更新時刻は変わるが、
     * **名前に入っているのは起動した時刻そのもの**で、こちらは変わらない。
     *
     * **名前を日付として読めないものは消さない。** 利用者が置いたメモかもしれない。
     */
    fun prune(today: LocalDate) {
        val oldestKept = today.minusDays(keepDays - 1)
        newestFirst()
            .filter { path -> startedOn(path)?.isBefore(oldestKept) == true }
            .forEach { runCatching { it.deleteIfExists() } }
    }

    /**
     * 同じ秒に2回始まったときの逃げ道。
     *
     * 単一起動（docs/adr/0079 決定7）があるので普通は起きないが、
     * **開発ツリーからの起動と配布物が重なる**ことはある。
     * 上書きすると前のログが消えるので、名前をずらす。
     */
    private tailrec fun vacantPath(base: String, attempt: Int): Path {
        val name = if (attempt == 0) "$base$SUFFIX" else "${base}_$attempt$SUFFIX"
        val candidate = directory.resolve(name)
        return if (!Files.exists(candidate)) candidate else vacantPath(base, attempt + 1)
    }

    companion object {

        /** 残す日数。**今日を含めて数える**（docs/adr/0085 決定1・2）。 */
        const val KEEP_DAYS = 30L

        const val SUFFIX = ".log"

        /** 置き場の名前。`%LOCALAPPDATA%\NutPlayer` の下に作る。 */
        const val DIRECTORY = "logs"

        private const val DATE_LENGTH = 8

        private val NAME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")

        private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd")

        /**
         * 名前の先頭 8 文字を起動日として読む。読めなければ null。
         *
         * **null は「消さない」を意味する。** こちらが作ったと確信できるものだけ消す。
         */
        fun startedOn(path: Path): LocalDate? {
            val name = path.name
            if (name.length < DATE_LENGTH) return null
            return try {
                LocalDate.parse(name.take(DATE_LENGTH), DATE)
            } catch (_: DateTimeParseException) {
                null
            }
        }
    }
}
