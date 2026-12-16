package com.mixednuts.nutplayer.desktop.log

/**
 * どこまで記録するか（docs/adr/0082 決定1）。
 *
 * **段は4つあるが、利用者が選ぶのは2つ。**
 * 段ごとに細かく選ばせると、要るものが落ちている組み合わせを作れてしまう。
 */
enum class LogDetail {

    /**
     * 標準。`ERROR` / `WARN` と、**数え上げた [Milestone] 付きの `INFO` だけ**。
     *
     * **既定はこちら**（決定5）。
     */
    Standard,

    /** 調査用。**全部**（`DEBUG` まで）。 */
    Diagnostic,
    ;

    /**
     * この行を書くか。
     *
     * [milestone] が非 null の `INFO` は**標準でも出す**（決定4）。
     * `ERROR` と `WARN` は [milestone] に関係なく常に出す。
     */
    fun allows(level: LogLevel, milestone: Milestone?): Boolean = when (this) {
        Diagnostic -> true
        Standard -> when (level) {
            LogLevel.ERROR, LogLevel.WARN -> true
            LogLevel.INFO -> milestone != null
            LogLevel.DEBUG -> false
        }
    }

    /** 画面と記録に出す呼び名。 */
    val label: String get() = if (this == Standard) "標準" else "調査用"
}
