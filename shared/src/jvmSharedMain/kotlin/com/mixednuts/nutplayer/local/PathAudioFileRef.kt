package com.mixednuts.nutplayer.local

import com.mixednuts.nutplayer.domain.tag.AudioFileRef
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.fileSize
import kotlin.io.path.name

/**
 * ファイルシステム上の音源（docs/adr/0076 決定2）。
 *
 * Windows 版が使う。Android では**スコープドストレージのため使えない**
 * （コンパイルは通るが読めない。docs/adr/0076 背景2）。
 *
 * [sizeBytes] は**作るときに1度だけ測る。** 走査が既に属性を読んでいるので
 * （`Files.walkFileTree` が `BasicFileAttributes` を渡してくる）、
 * 分かっているなら渡してもらう。渡されなければここで測る。
 */
class PathAudioFileRef(
    private val path: Path,
    override val sizeBytes: Long = runCatching { path.fileSize() }.getOrDefault(0L),
) : AudioFileRef {

    /** **ファイル名だけ。** 相対パスを渡すと点を含むフォルダ名で拡張子を取り違える。 */
    override val fileName: String = path.name

    override fun openStream(): InputStream = Files.newInputStream(path)
}
