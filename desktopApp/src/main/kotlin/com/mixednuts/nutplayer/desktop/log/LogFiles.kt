package com.mixednuts.nutplayer.desktop.log

import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.name

/**
 * 記録の置き場と世代（docs/adr/0082 決定3）。
 *
 * ```
 * %LOCALAPPDATA%\NutPlayer\logs\
 * ├ 20261216_210412.log      ← いま書いているもの
 * ├ 20261215_193055.log
 * └ …（新しい順に [keep] 本。それより古いものは消す）
 * ```
 *
 * **名前に時刻を入れる**（見本に倣う）。`.1.log` → `.2.log` と繰り下げる方式は採らない。
 * 起動のたびに全部を改名することになり、**1本でも掴まれていると途中で失敗して穴が空く。**
 * 時刻の名前なら**辞書順が時刻順**なので、古いものを消すだけで済む。
 *
 * **1起動1本。** サイズでは切らない。切ると1つの起動が複数ファイルに割れ、
 * 「この症状が出た起動」を切り出せなくなる。
 */
class LogFiles(
    private val directory: Path,
    private val keep: Int = KEEP,
) {

    /**
     * 新しい1本を作る。**作ってから古いものを消す**ので、
     * いま作った分も [keep] のうちの1本に数える。
     */
    fun create(at: LocalDateTime): Path {
        directory.createDirectories()
        val path = vacantPath(NAME.format(at), attempt = 0)
        Files.createFile(path)
        prune()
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

    /** [keep] 本を超えた古いものを消す。 */
    fun prune() {
        newestFirst().drop(keep).forEach { runCatching { it.deleteIfExists() } }
    }

    /**
     * 同じ秒に2回始まったときの逃げ道。
     *
     * 単一起動（docs/adr/0079 決定7）があるので普通は起きないが、
     * **開発ツリーからの起動と配布物が重なる**ことはある。
     * 上書きすると前の記録が消えるので、名前をずらす。
     */
    private tailrec fun vacantPath(base: String, attempt: Int): Path {
        val name = if (attempt == 0) "$base$SUFFIX" else "${base}_$attempt$SUFFIX"
        val candidate = directory.resolve(name)
        return if (!Files.exists(candidate)) candidate else vacantPath(base, attempt + 1)
    }

    companion object {

        /** 残す本数（docs/adr/0082 決定3）。 */
        const val KEEP = 5

        const val SUFFIX = ".log"

        /** 置き場の名前。`%LOCALAPPDATA%\NutPlayer` の下に作る。 */
        const val DIRECTORY = "logs"

        private val NAME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
    }
}
