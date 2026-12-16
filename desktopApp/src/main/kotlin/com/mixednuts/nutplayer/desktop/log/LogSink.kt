package com.mixednuts.nutplayer.desktop.log

import java.io.BufferedWriter
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/** 記録の行き先。 */
interface LogSink : AutoCloseable {

    /** 1行書く。**改行はこちらが付ける。** */
    fun write(line: String)
}

/**
 * 標準出力へ出す。
 *
 * **配布物では誰も見ていない**（jpackage のランチャは GUI サブシステムなので捨てられる）。
 * それでも残すのは、`probe` や `scripts/run-desktop.ps1` から動かすときに
 * **こちらの方が速い**から（docs/adr/0082 決定3）。
 */
object ConsoleLogSink : LogSink {

    override fun write(line: String) = println(line)

    override fun close() = Unit
}

/**
 * ファイルへ出す（docs/adr/0082 決定3）。
 *
 * **1行ごとに掃き出す。** 溜めると落ちる直前の行が消える。
 * 見本（RoboOperator）の記録で時刻が前後していたのも溜め込みが原因で、
 * **これが無いと「落ちる前に何をしていたか」が読めない。**
 */
class FileLogSink(path: Path) : LogSink {

    private val writer: BufferedWriter = Files.newBufferedWriter(
        path,
        StandardCharsets.UTF_8,
        StandardOpenOption.CREATE,
        StandardOpenOption.APPEND,
    )

    override fun write(line: String) {
        writer.write(line)
        writer.newLine()
        writer.flush()
    }

    override fun close() = writer.close()
}
