package com.mixednuts.nutplayer.desktop.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicReference

/**
 * 書き手の振る舞い（docs/adr/0082 決定1・2・6）。
 *
 * **溜めてから流すところ**がいちばん壊れやすい。
 * 起動直後の行はまだ組が決まっておらず、素通りさせると
 * 標準の筆頭に挙げた「起動と版」がいちばん出ないことになる。
 */
class LogWriterTest {

    private val at = LocalDateTime.of(2026, 12, 16, 21, 4, 12, 118_000_000)

    private class Recorder : LogSink {
        private val held = AtomicReference<List<String>>(emptyList())
        val lines: List<String> get() = held.get()
        override fun write(line: String) = held.updateAndGet { it + line }.let { }
        override fun close() = Unit
    }

    private fun writerOf(sink: LogSink) = LogWriter(listOf(sink), now = { at })

    @Test
    fun `組が決まる前の行は溜まる`() {
        val sink = Recorder()
        val writer = writerOf(sink)

        writer.milestone(Milestone.STARTUP, "起動しました。")

        assertEquals(emptyList<String>(), sink.lines)
        assertNull(writer.current)
    }

    /** **これを落とすと起動の行が消える。** */
    @Test
    fun `組が決まると溜めていた行が流れる`() {
        val sink = Recorder()
        val writer = writerOf(sink)
        writer.milestone(Milestone.STARTUP, "起動しました。")

        writer.decide(LogDetail.Standard)

        assertEquals(listOf("2026/12/16 21:04:12.118 | INFO    | 起動しました。"), sink.lines)
    }

    @Test
    fun `溜めていた行も組の目で選り分ける`() {
        val sink = Recorder()
        val writer = writerOf(sink)
        writer.debug("細かい話")
        writer.milestone(Milestone.AUDIO, "AUDIO [機器]")
        writer.warn("あやしい")

        writer.decide(LogDetail.Standard)

        // **DEBUG は落ちる。** 溜めている間も標準の目は変わらない。
        assertEquals(
            listOf(
                "2026/12/16 21:04:12.118 | INFO    | AUDIO [機器]",
                "2026/12/16 21:04:12.118 | WARN    | あやしい",
            ),
            sink.lines,
        )
    }

    @Test
    fun `調査用なら溜めていた DEBUG も流れる`() {
        val sink = Recorder()
        val writer = writerOf(sink)
        writer.debug("細かい話")

        writer.decide(LogDetail.Diagnostic)

        assertEquals(listOf("2026/12/16 21:04:12.118 | DEBUG   | 細かい話"), sink.lines)
    }

    @Test
    fun `溜まりは一度流したら空になる`() {
        val sink = Recorder()
        val writer = writerOf(sink)
        writer.warn("1回目")
        writer.decide(LogDetail.Standard)

        writer.decide(LogDetail.Diagnostic)

        assertEquals(1, sink.lines.size)
    }

    @Test
    fun `決まった後の行はその場で出る`() {
        val sink = Recorder()
        val writer = writerOf(sink)
        writer.decide(LogDetail.Standard)

        writer.error("だめ")

        assertEquals(listOf("2026/12/16 21:04:12.118 | ERROR   | だめ"), sink.lines)
    }

    /** **切り替えは即座に効く**（決定5）。次の起動からではない。 */
    @Test
    fun `組を切り替えるとその場から効く`() {
        val sink = Recorder()
        val writer = writerOf(sink)
        writer.decide(LogDetail.Standard)
        writer.debug("出ない")

        writer.decide(LogDetail.Diagnostic)
        writer.debug("出る")

        assertEquals(listOf("2026/12/16 21:04:12.118 | DEBUG   | 出る"), sink.lines)
    }

    /** ヘッダは**組に関係なく必ず出る**（決定2）。 */
    @Test
    fun `ヘッダは組が決まる前でも出る`() {
        val sink = Recorder()
        val writer = writerOf(sink)

        writer.header(LogHeader(system = "Windows 11", product = "NutPlayer 1.9.2", runtime = "22", user = "tukasa"))

        assertEquals(
            listOf(
                "SYSTEM [Windows 11]",
                "PRODUCT [NutPlayer 1.9.2]",
                "RUNTIME [22]",
                "USER [tukasa]",
                "記録を開始しました。",
            ),
            sink.lines,
        )
    }

    /** 伏せるのは**書く直前の1箇所**（決定6）。呼ぶ側は気にしない。 */
    @Test
    fun `書き出すときに伏せる`() {
        val sink = Recorder()
        val writer = writerOf(sink)
        writer.decide(LogDetail.Diagnostic)

        writer.debug("""{"access_token":"abc123"}""")

        assertTrue(sink.lines.single().contains("*****"))
        assertTrue(sink.lines.none { it.contains("abc123") })
    }

    @Test
    fun `例外は続きの行として出る`() {
        val sink = Recorder()
        val writer = writerOf(sink)
        writer.decide(LogDetail.Standard)

        writer.error("落ちた", IllegalStateException("だめ"))

        assertEquals("2026/12/16 21:04:12.118 | ERROR   | 落ちた", sink.lines.first())
        assertTrue(sink.lines.drop(1).first().contains("IllegalStateException"))
    }

    /** 1つの行き先が壊れても**他へは書く。** 記録が取れないことでアプリを止めない。 */
    @Test
    fun `行き先が投げても止まらない`() {
        val broken = object : LogSink {
            override fun write(line: String) = error("書けない")
            override fun close() = Unit
        }
        val sink = Recorder()
        val writer = LogWriter(listOf(broken, sink), now = { at })
        writer.decide(LogDetail.Standard)

        writer.error("だめ")

        assertEquals(1, sink.lines.size)
    }
}
