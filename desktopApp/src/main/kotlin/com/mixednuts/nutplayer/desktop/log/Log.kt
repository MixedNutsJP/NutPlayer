package com.mixednuts.nutplayer.desktop.log

import java.nio.file.Path
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicReference

/**
 * アプリのどこからでも呼べる記録の口（docs/adr/0082）。
 *
 * **注入ではなく大域に置いてある。** `WasapiAudioOutput` や `DesktopPlayer` は
 * `AppComponent` を渡されておらず、渡すためだけに経路を通すと
 * **再生スレッドの構成が記録の都合で変わる。**
 * 置き換え可能な状態は [AtomicReference] で持ち、`var` は使わない。
 *
 * ## 立ち上げる前でも落とさない
 *
 * 既定は**標準出力へ全部出す**書き手。`probe` から叩いたときに
 * これまでの `println` と同じ見え方になる（`*Probe.kt` は触っていない）。
 * [start] を呼ぶとファイルへも書くものへ差し替わり、
 * **組が決まるまで溜める**状態に入る（決定2）。
 */
object Log {

    /**
     * いまの書き手。
     *
     * 既定は**標準出力だけ・組は調査用**。`probe` と開発ツリーのための姿で、
     * アプリは [start] で差し替える。
     */
    private val writer = AtomicReference(
        LogWriter(listOf(ConsoleLogSink)).apply { decide(LogDetail.Diagnostic) },
    )

    /** 書いている先。[start] を呼ぶまでは null。 */
    private val file = AtomicReference<Path?>(null)

    /** いま書いているファイル。無ければ null。 */
    val currentFile: Path? get() = file.get()

    /** いま効いている組。まだ決まっていなければ null。 */
    val detail: LogDetail? get() = writer.get().current

    /**
     * ファイルへも書き始める（決定3）。**[header] を即座に書く。**
     *
     * 組はまだ決めない。[decide] が呼ばれるまでの行は溜まる。
     *
     * @return 書き始めたファイル。作れなければ null（**記録が取れなくてもアプリは動かす**）
     */
    fun start(directory: Path, header: LogHeader, at: LocalDateTime = LocalDateTime.now()): Path? {
        val path = runCatching { LogFiles(directory).create(at) }.getOrNull()
        val sinks = listOfNotNull(
            ConsoleLogSink,
            path?.let { runCatching { FileLogSink(it) }.getOrNull() },
        )

        writer.getAndSet(LogWriter(sinks)).close()
        file.set(path)
        writer.get().header(header)
        return path
    }

    /** 組を決める・切り替える（決定5）。 */
    fun decide(detail: LogDetail) = writer.get().decide(detail)

    fun error(message: String, cause: Throwable? = null) = writer.get().error(message, cause)

    fun warn(message: String, cause: Throwable? = null) = writer.get().warn(message, cause)

    /** 調査用でしか出ない `INFO`。 */
    fun info(message: String) = writer.get().info(message)

    /** **標準でも出す `INFO`**（決定4）。 */
    fun milestone(milestone: Milestone, message: String) = writer.get().milestone(milestone, message)

    fun debug(message: String) = writer.get().debug(message)

    /** 終わるときに呼ぶ。**閉じないと最後の行が落ちる環境がある。** */
    fun close() {
        writer.getAndSet(
            LogWriter(listOf(ConsoleLogSink)).apply { decide(LogDetail.Diagnostic) },
        ).close()
        file.set(null)
    }
}
