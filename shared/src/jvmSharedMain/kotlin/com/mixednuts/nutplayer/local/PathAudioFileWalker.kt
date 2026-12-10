package com.mixednuts.nutplayer.local

import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.extension

/**
 * ファイルシステムを歩く（docs/adr/0076 決定3）。
 *
 * Windows 版が使う。**Android では使えない** — コンパイルは通るが、
 * スコープドストレージのため読めない（docs/adr/0076 背景2 / 却下案の最後）。
 *
 * **`Files.walk` ではなく `walkFileTree` を使う**（2026-12-10 実測。docs/adr/0070 決定9）。
 * `walk` は `Path` しか渡してくれないので、大きさと更新時刻を取るのに
 * `readAttributes` を**もう一度**呼ぶことになる。歩く側は既に属性を取っているので、
 * **同じ情報のために往復が2倍**になる。SMB 越しではそこが支配的だった。
 */
class PathAudioFileWalker(
    private val root: Path,
    /** 拾う拡張子（小文字・ドット無し）。 */
    private val audioExtensions: Set<String>,
) : AudioFileWalker {

    /**
     * **遅延列にしない。** `walkFileTree` は訪問側がコールバックを握るので、
     * 遅延にするとスレッドか継続が要る。走査はまとめて走らせる前提なので、
     * ここは素直に集めてから返す。
     */
    override fun walk(): Sequence<WalkedFile> {
        if (!Files.isDirectory(root)) return emptySequence()

        val found = mutableListOf<WalkedFile>()
        Files.walkFileTree(
            root,
            object : SimpleFileVisitor<Path>() {
                override fun visitFile(path: Path, attributes: BasicFileAttributes): FileVisitResult {
                    if (attributes.isRegularFile && path.extension.lowercase() in audioExtensions) {
                        found.add(toWalked(path, attributes))
                    }
                    return FileVisitResult.CONTINUE
                }

                /**
                 * **1つ読めなくても歩き続ける。**
                 * 権限の無いフォルダが1つあるだけで全部出ない、という状態を作らない。
                 */
                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult =
                    FileVisitResult.CONTINUE
            },
        )
        return found.asSequence()
    }

    private fun toWalked(path: Path, attributes: BasicFileAttributes): WalkedFile = WalkedFile(
        // **区切りを `/` に揃える。** id の素になるので、OS で変わってはいけない。
        relativePath = root.relativize(path).toString().replace(WINDOWS_SEPARATOR, '/'),
        sizeBytes = attributes.size(),
        lastModifiedMillis = attributes.lastModifiedTime().toMillis(),
        // 大きさは歩く過程で分かっているので渡す。測り直させない。
        ref = PathAudioFileRef(path, attributes.size()),
    )

    private companion object {
        /**
         * Windows の区切り。**文字リテラルを避けて定数に逃がしている。**
         *
         * `'\\'` はソースに書けるが、生成や置換を通すたびに1つに潰れる事故が起きる
         * （2026-12-11 に実際に潰れてコンパイルが落ちた）。
         */
        val WINDOWS_SEPARATOR: Char = 92.toChar()
    }
}
