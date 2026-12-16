package com.mixednuts.nutplayer.desktop.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2つの組の出し分け（docs/adr/0082 決定1・4）。
 *
 * **ここが「標準で何が出るか」の仕様。**
 * 決定4 の表を変えるときは、この試験も一緒に直す。
 */
class LogDetailTest {

    @Test
    fun `標準でもエラーと警告は必ず出る`() {
        assertTrue(LogDetail.Standard.allows(LogLevel.ERROR, milestone = null))
        assertTrue(LogDetail.Standard.allows(LogLevel.WARN, milestone = null))
    }

    @Test
    fun `標準では数え上げた INFO だけ出る`() {
        assertTrue(LogDetail.Standard.allows(LogLevel.INFO, Milestone.AUDIO))
        assertFalse(LogDetail.Standard.allows(LogLevel.INFO, milestone = null))
    }

    @Test
    fun `標準では DEBUG は出ない`() {
        assertFalse(LogDetail.Standard.allows(LogLevel.DEBUG, milestone = null))
        // **節目が付いていても DEBUG は出さない。** 節目は INFO の出し分けのためのもの。
        assertFalse(LogDetail.Standard.allows(LogLevel.DEBUG, Milestone.AUDIO))
    }

    @Test
    fun `調査用はすべて出る`() {
        LogLevel.entries.forEach { level ->
            assertTrue("$level", LogDetail.Diagnostic.allows(level, milestone = null))
        }
    }

    /** 決定4 の表に挙げた5つ。**増やすなら文書も直すこと。** */
    @Test
    fun `標準で出す節目は5つ`() {
        assertEquals(
            listOf(
                Milestone.STARTUP,
                Milestone.SHUTDOWN,
                Milestone.LIBRARY,
                Milestone.AUDIO,
                Milestone.UPDATE,
            ),
            Milestone.entries,
        )
    }

    @Test
    fun `既定は標準`() {
        // 保存値が無いときに何が効くかは DesktopSettingsStore が決めるが、
        // **並びの先頭を標準にしておく**（enum の既定を取り違えても標準に倒れる）。
        assertEquals(LogDetail.Standard, LogDetail.entries.first())
    }

    @Test
    fun `呼び名は標準と調査用`() {
        assertEquals("標準", LogDetail.Standard.label)
        assertEquals("調査用", LogDetail.Diagnostic.label)
    }
}
