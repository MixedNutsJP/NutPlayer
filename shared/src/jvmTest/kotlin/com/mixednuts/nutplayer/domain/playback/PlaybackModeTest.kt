package com.mixednuts.nutplayer.domain.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackModeTest {

    /** 利用者が指定した巡回の順。**順序が仕様**なので直書きで固定する。 */
    private val cycle = listOf(
        PlaybackMode.SEQUENTIAL,
        PlaybackMode.REPEAT_ALL,
        PlaybackMode.REPEAT_ONE,
        PlaybackMode.SHUFFLE,
        PlaybackMode.SHUFFLE_REPEAT_ALL,
    )

    @Test
    fun `巡回は5状態で1周する`() {
        val visited = cycle.indices.runningFold(PlaybackMode.SEQUENTIAL) { mode, _ -> mode.next() }

        // 先頭から5回たどると、順に巡って先頭へ戻る。
        assertEquals(cycle + PlaybackMode.SEQUENTIAL, visited)
    }

    @Test
    fun `シャッフルと1曲リピートの組は巡回に現れない`() {
        val reachable = cycle.map { it.next() }

        assertFalse(
            "巡回で SHUFFLE_REPEAT_ONE に到達してはいけない",
            PlaybackMode.SHUFFLE_REPEAT_ONE in reachable,
        )
    }

    @Test
    fun `外部から入り込んだ組も巡回に合流できる`() {
        // 通知や Bluetooth から (shuffle, ONE) になったときの出口。
        assertEquals(PlaybackMode.SEQUENTIAL, PlaybackMode.SHUFFLE_REPEAT_ONE.next())
    }

    @Test
    fun `どの値からでも巡回に入れば5回以内で先頭へ戻る`() {
        PlaybackMode.entries.forEach { start ->
            val reached = (1..PlaybackMode.entries.size).runningFold(start) { mode, _ -> mode.next() }
            assertTrue(
                "$start から SEQUENTIAL へ戻れない: $reached",
                PlaybackMode.SEQUENTIAL in reached,
            )
        }
    }

    @Test
    fun `of はシャッフルとリピートの全組み合わせを解決できる`() {
        val combinations = listOf(false, true).flatMap { shuffle ->
            RepeatMode.entries.map { repeat -> shuffle to repeat }
        }

        // 6組すべてに値があること（= of が全域であること）。
        // 1つでも欠けると first() が例外を投げる。
        val resolved = combinations.map { (shuffle, repeat) -> PlaybackMode.of(shuffle, repeat) }

        assertEquals(combinations.size, resolved.size)
        assertEquals("同じ組に2つの値が対応してはいけない", resolved.size, resolved.distinct().size)
        assertEquals(PlaybackMode.entries.toSet(), resolved.toSet())
    }

    @Test
    fun `of は与えた組をそのまま持つ値を返す`() {
        PlaybackMode.entries.forEach { mode ->
            assertEquals(mode, PlaybackMode.of(mode.shuffleEnabled, mode.repeat))
        }
    }

    @Test
    fun `withShuffle はリピートの段を変えない`() {
        PlaybackMode.entries.forEach { mode ->
            listOf(false, true).forEach { enabled ->
                val result = mode.withShuffle(enabled)
                assertEquals("リピートの段が変わった: $mode -> $result", mode.repeat, result.repeat)
                assertEquals(enabled, result.shuffleEnabled)
            }
        }
    }

    @Test
    fun `withShuffle で1曲リピート中にシャッフルを載せると6番目になる`() {
        // 巡回では到達しない値だが、シャッフル再生ボタンからは入り得る。
        assertEquals(
            PlaybackMode.SHUFFLE_REPEAT_ONE,
            PlaybackMode.REPEAT_ONE.withShuffle(true),
        )
    }

    @Test
    fun `保存名から復元できる`() {
        PlaybackMode.entries.forEach { mode ->
            assertEquals(mode, PlaybackMode.ofNameOrDefault(mode.name))
        }
    }

    @Test
    fun `未知の保存名と欠損は既定に落ちる`() {
        assertEquals(PlaybackMode.SEQUENTIAL, PlaybackMode.Default)
        assertEquals(PlaybackMode.Default, PlaybackMode.ofNameOrDefault(null))
        assertEquals(PlaybackMode.Default, PlaybackMode.ofNameOrDefault(""))
        // 将来の版が保存した値を古い版が読む場合。
        assertEquals(PlaybackMode.Default, PlaybackMode.ofNameOrDefault("SHUFFLE_REPEAT_TWICE"))
        // 序数で保存していたら壊れることの裏返し。名前でしか解決しない。
        assertEquals(PlaybackMode.Default, PlaybackMode.ofNameOrDefault("0"))
    }

    @Test
    fun `すべての値にラベルがある`() {
        PlaybackMode.entries.forEach { mode ->
            assertTrue("${mode.name} にラベルが無い", mode.label.isNotBlank())
        }
        assertEquals(
            "ラベルが重複すると画面で区別できない",
            PlaybackMode.entries.size,
            PlaybackMode.entries.map { it.label }.distinct().size,
        )
    }
}
