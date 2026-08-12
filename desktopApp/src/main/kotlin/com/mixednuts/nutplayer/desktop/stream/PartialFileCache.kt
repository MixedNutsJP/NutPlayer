package com.mixednuts.nutplayer.desktop.stream

import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/**
 * 落としかけの音源を置くファイル（docs/adr/0043）。
 *
 * ```
 * <cache>/<trackId>.part   落としかけ。穴が空いていることがある
 * <cache>/<trackId>        穴なく揃ったもの。次からはこちらを直接開く
 * ```
 *
 * **揃うまで本ファイルにしない。** 途中で切れたものを本ファイルとして残すと、
 * 次回それを「完成品」として再生してしまう。
 *
 * 昇格（`.part` → 本ファイル）は [close] でだけ行う。Windows は開いたままの
 * ファイルを移動できないので、**チャンネルを閉じた後でなければならない。**
 */
class PartialFileCache(
    private val partialPath: Path,
    private val completePath: Path,
) {
    private val ranges = ByteRanges()

    /**
     * **前回の落としかけは捨てる**（`TRUNCATE_EXISTING`）。
     *
     * どこまで落ちているかを覚えているのは [ByteRanges] で、これは**メモリの上にしか無い**。
     * 中身だけ残っていても「読んでよい区間」が分からないので、残しても使えない。
     * 残すと、ファイルの長さと記録が食い違って読み解きにくくなるだけ。
     */
    private val channel: FileChannel = FileChannel.open(
        partialPath,
        StandardOpenOption.CREATE,
        StandardOpenOption.READ,
        StandardOpenOption.WRITE,
        StandardOpenOption.TRUNCATE_EXISTING,
    )

    /**
     * 落とした分を書き込む。**位置指定で書く**ので、飛んだ先から書いても壊れない
     * （間は穴になる。穴の在り処は [ByteRanges] が覚えている）。
     */
    fun write(offset: Long, data: ByteArray, length: Int) {
        if (length <= 0) return
        writeFully(ByteBuffer.wrap(data, 0, length), offset)
        ranges.add(offset, offset + length)
    }

    /**
     * [offset] から手元にある分だけ [target] へ読む。読めたバイト数を返す。
     *
     * **手元に無い分は読まない。** 待ち合わせは呼び出し側（[RemoteAudioBytes]）の仕事。
     */
    fun read(offset: Long, target: ByteBuffer): Int {
        val available = ranges.availableFrom(offset)
        if (available <= 0L) return 0

        val limit = minOf(available, target.remaining().toLong()).toInt()
        val slice = target.slice().limit(limit)
        val read = readFully(slice, offset)
        target.position(target.position() + read)
        return read
    }

    fun availableFrom(offset: Long): Long = ranges.availableFrom(offset)

    fun firstGap(total: Long): Long = ranges.firstGap(total)

    fun isComplete(total: Long): Boolean = ranges.isComplete(total)

    /**
     * 閉じる。穴なく揃っていれば本ファイルへ昇格させる。
     *
     * [totalBytes] が分からないうち（0 以下）は昇格させない。
     */
    fun close(totalBytes: Long) {
        val complete = totalBytes > 0 && ranges.isComplete(totalBytes)
        runCatching { channel.close() }

        if (complete) {
            runCatching {
                Files.move(partialPath, completePath, StandardCopyOption.REPLACE_EXISTING)
            }.onFailure { println("[cache] 昇格に失敗: $it") }
        }
    }

    /** 書き切るまで回す。`FileChannel` は一度で書き切るとは限らない。 */
    private tailrec fun writeFully(buffer: ByteBuffer, position: Long) {
        if (!buffer.hasRemaining()) return
        val written = channel.write(buffer, position)
        if (written <= 0) return
        writeFully(buffer, position + written)
    }

    /** 読み切るまで回す。返すのは読めた合計。 */
    private tailrec fun readFully(buffer: ByteBuffer, position: Long, done: Int = 0): Int {
        if (!buffer.hasRemaining()) return done
        val read = channel.read(buffer, position)
        if (read <= 0) return done
        return readFully(buffer, position + read, done + read)
    }
}
