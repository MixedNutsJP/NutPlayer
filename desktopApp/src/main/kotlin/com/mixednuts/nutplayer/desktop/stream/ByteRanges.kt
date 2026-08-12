package com.mixednuts.nutplayer.desktop.stream

import java.util.concurrent.atomic.AtomicReference

/**
 * すでに手元にあるバイト区間の集合（docs/adr/0043）。
 *
 * サーバから Range で少しずつ取ると、手元のファイルには**穴が空く**。
 * どこが読めてどこが読めないかを知らないと、穴を音として鳴らしてしまう。
 *
 * 区間は重なりと隣接を畳んで持つので、**素直に前から落としている限り要素は1つ**。
 * 増えるのはシークで飛んだときだけ。
 *
 * `var` を使わずに変化を表すため、不変のリストを [AtomicReference] で入れ替える
 * （docs/06-coding-standards.md §1.2）。
 */
class ByteRanges {

    private val spans = AtomicReference<List<Span>>(emptyList())

    /** 半開区間 `[from, until)`。 */
    data class Span(val from: Long, val until: Long)

    /** いま持っている区間。並びは昇順で、重なりも隣接も無い。 */
    val snapshot: List<Span> get() = spans.get()

    /** `[from, until)` を足す。すでにある区間と重なっていれば畳む。 */
    fun add(from: Long, until: Long) {
        require(from >= 0) { "from が負: $from" }
        require(until >= from) { "until < from: $until < $from" }
        if (until == from) return
        spans.updateAndGet { merged(it, Span(from, until)) }
    }

    /**
     * [offset] から**連続して**読めるバイト数。0 ならその位置はまだ手元に無い。
     *
     * 途切れた先まで数えないのが要点。数えると穴を読ませることになる。
     */
    fun availableFrom(offset: Long): Long =
        spans.get()
            .firstOrNull { offset >= it.from && offset < it.until }
            ?.let { it.until - offset }
            ?: 0L

    /**
     * 先頭から [total] までで**最初に欠けている位置**。欠けが無ければ -1。
     *
     * 落とし直す先を決めるのに使う。
     */
    fun firstGap(total: Long): Long {
        if (total <= 0) return -1L
        val head = spans.get().firstOrNull() ?: return 0L
        if (head.from > 0L) return 0L
        return if (head.until >= total) -1L else head.until
    }

    /** 先頭から [total] まで穴なく揃っているか。 */
    fun isComplete(total: Long): Boolean = firstGap(total) < 0L

    private fun merged(current: List<Span>, added: Span): List<Span> =
        (current + added).sortedBy { it.from }.fold(emptyList()) { folded, span ->
            val last = folded.lastOrNull()
            if (last != null && span.from <= last.until) {
                // 重なるか隣り合う。1つに畳む。
                folded.dropLast(1) + Span(last.from, maxOf(last.until, span.until))
            } else {
                folded + span
            }
        }
}
