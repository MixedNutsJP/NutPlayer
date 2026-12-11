package com.mixednuts.nutplayer.desktop.openfile

import com.mixednuts.nutplayer.desktop.data.DesktopStorage
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.concurrent.atomic.AtomicReference

/**
 * 2つ目のプロセスを立てない（docs/adr/0079 決定7）。
 *
 * **関連付けを入れる前にこれが要る。** 入れると、エクスプローラで
 * ダブルクリックするたびに新しいプロセスが立つ。
 *
 * ```
 * NutPlayer が起動中
 *   ↓ X.flac をダブルクリック
 * 2つ目のプロセス
 *   ↓
 * **排他モードだと音声デバイスを開けない**（1つ目が占有している）
 * ```
 *
 * 共有モードなら両方鳴って**音が重なる。** どちらにしても壊れた体験になる。
 *
 * ## ソケットを開かない
 *
 * 一般的な作りだが、**ファイアウォールの許可を求めることになる。**
 * 置き場は既に [DesktopStorage] があるので、ファイルで足りる。
 *
 * ## ロックの持ち主がプロセスごと消えても戻る
 *
 * [FileLock] は OS が持つので、**落ちても解放される。**
 * 「前回異常終了したら二度と起動できない」状態にならない。
 */
object SingleInstance {

    /**
     * 自分が1つ目かを決める。
     *
     * **ロックは返さずに持ち続ける。** 解放するとプロセスが生きている間に
     * 2つ目が立ててしまう。プロセスの終了で OS が解放する。
     *
     * **取れなかったら [requestOpen] で渡して自分は終わる。**
     */
    fun claim(): Boolean {
        val channel = runCatching {
            FileChannel.open(
                lockFile(),
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE,
            )
        }.getOrNull() ?: return true

        /*
         * **取れなければ `null`。** `tryLock` は他プロセスが握っていると
         * null を返す（例外ではない）。同一プロセス内の二重取得だけが
         * `OverlappingFileLockException` になるので、そこは握って true にする
         * （自分が持っているなら自分が1つ目）。
         */
        val lock: FileLock? = runCatching { channel.tryLock() }.getOrElse { return true }

        if (lock == null) {
            runCatching { channel.close() }
            return false
        }

        held.set(lock)
        return true
    }

    /**
     * 1つ目へ「これを開いて」と渡す（docs/adr/0079 決定7）。
     *
     * **失敗しても投げない。** 渡せなければ鳴らないだけで、
     * 2つ目のプロセスを生かす理由にはならない。
     */
    fun requestOpen(path: String) {
        runCatching {
            Files.createDirectories(DesktopStorage.directory)
            Files.writeString(requestFile(), path)
        }
    }

    /**
     * 渡されたものを1件取り出す。**取ったら消す。**
     *
     * 残すと見張るたびに同じものを鳴らし直す
     * （Android 側で招待リンクが再送された件と同じ性質。docs/adr/0021）。
     */
    fun consumeRequest(): String? {
        val file = requestFile()
        val content = runCatching {
            if (!Files.isRegularFile(file)) return null
            Files.readString(file)
        }.getOrNull()

        runCatching { Files.deleteIfExists(file) }
        return content?.trim()?.takeIf { it.isNotEmpty() }
    }

    /**
     * 持っているロック。**解放しない**ので留め置くだけ。
     *
     * `var` を使わない（docs/06-coding-standards.md §1）。
     */
    private val held = AtomicReference<FileLock?>(null)

    private fun lockFile(): Path {
        runCatching { Files.createDirectories(DesktopStorage.directory) }
        return DesktopStorage.directory.resolve(LOCK_FILE_NAME)
    }

    private fun requestFile(): Path = DesktopStorage.directory.resolve(REQUEST_FILE_NAME)

    private const val LOCK_FILE_NAME = "instance.lock"

    private const val REQUEST_FILE_NAME = "open-request"
}
