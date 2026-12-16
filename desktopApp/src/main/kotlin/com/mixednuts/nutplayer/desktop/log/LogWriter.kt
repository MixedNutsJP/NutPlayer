package com.mixednuts.nutplayer.desktop.log

import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicReference

/**
 * 記録を実際に書く（docs/adr/0082）。
 *
 * ## 組が決まる前に溜める
 *
 * 起動直後は**まだトグルの値が読めない**（設定ファイルを開く前）。
 * そこで捨てると「起動と版」「同梱物」といった、いちばん要る行が落ちる。
 * [decide] が呼ばれるまで溜めておき、決まった時点で**その組の目で**流す。
 *
 * **[header] だけは溜めない。** 組に関係なく必ず書く（決定2）。
 *
 * ## 書き込みは溜め込まない
 *
 * [LogSink] の側で1行ごとに掃き出す。ここでまとめない。
 * **落ちる直前の行が消えると、この仕組みを入れた意味がほとんど無くなる。**
 */
class LogWriter(
    private val sinks: List<LogSink>,
    private val mask: SecretMask = SecretMask(),
    private val now: () -> LocalDateTime = LocalDateTime::now,
) : AutoCloseable {

    /**
     * 決まった組。**null は「まだ決まっていない」。**
     *
     * `var` の代わりに `val` の [AtomicReference] を持つ（docs/06 §1.2）。
     */
    private val detail = AtomicReference<LogDetail?>(null)

    /** 組が決まるまでの溜まり。決まったら捨てる。 */
    private val buffered = AtomicReference<List<LogEntry>>(emptyList())

    /** いま効いている組。まだ決まっていなければ null。 */
    val current: LogDetail? get() = detail.get()

    /** 先頭の環境を書く。**組に関係なく出す。** */
    fun header(header: LogHeader) = header.lines().forEach(::emit)

    /**
     * 組を決める。溜めていたぶんを**その組の目で**流す。
     *
     * 切り替えでも呼ぶ（決定5）。**押したら即座に効く。**
     * 2度目以降は溜まりが空なので、組を置き換えるだけになる。
     */
    fun decide(detail: LogDetail) {
        this.detail.set(detail)
        drain(detail)
    }

    fun error(message: String, cause: Throwable? = null) =
        log(LogLevel.ERROR, milestone = null, message = message, cause = cause)

    fun warn(message: String, cause: Throwable? = null) =
        log(LogLevel.WARN, milestone = null, message = message, cause = cause)

    /** 調査用でしか出ない `INFO`。標準でも出したいものは [milestone]。 */
    fun info(message: String) = log(LogLevel.INFO, milestone = null, message = message)

    /** **標準でも出す `INFO`**（決定4）。[Milestone] に数え上げたものだけ。 */
    fun milestone(milestone: Milestone, message: String) =
        log(LogLevel.INFO, milestone = milestone, message = message)

    fun debug(message: String) = log(LogLevel.DEBUG, milestone = null, message = message)

    private fun log(
        level: LogLevel,
        milestone: Milestone?,
        message: String,
        cause: Throwable? = null,
    ) {
        val entry = LogEntry(
            at = now(),
            level = level,
            milestone = milestone,
            message = message,
            trailing = cause?.let(::traceOf).orEmpty(),
        )

        when (val decided = detail.get()) {
            // まだ決まっていない。**捨てずに溜める。**
            null -> hold(entry)
            else -> if (decided.allows(level, milestone)) entry.format().forEach(::emit)
        }
    }

    /** 溜まりへ積む。**[AtomicReference] で持ち回る**ので、競っても落ちない。 */
    private tailrec fun hold(entry: LogEntry) {
        val held = buffered.get()
        /*
         * 溜めている間に [decide] が走り抜けたら、**溜まりへ積んでも誰も流さない。**
         * その場合は自分で書く。
         */
        val decided = detail.get()
        if (decided != null) {
            if (decided.allows(entry.level, entry.milestone)) entry.format().forEach(::emit)
            return
        }
        if (!buffered.compareAndSet(held, held + entry)) hold(entry)
    }

    /** 溜まりを流して空にする。 */
    private fun drain(detail: LogDetail) {
        val held = buffered.getAndSet(emptyList())
        held.filter { detail.allows(it.level, it.milestone) }
            .flatMap { it.format() }
            .forEach(::emit)
    }

    /** **伏せるのはここ1箇所**（決定6）。呼ぶ側に気をつけさせない。 */
    private fun emit(line: String) {
        val masked = mask.apply(line)
        sinks.forEach { runCatching { it.write(masked) } }
    }

    private fun traceOf(cause: Throwable): List<String> =
        cause.stackTraceToString().trimEnd().lines()

    override fun close() {
        sinks.forEach { runCatching { it.close() } }
    }
}
