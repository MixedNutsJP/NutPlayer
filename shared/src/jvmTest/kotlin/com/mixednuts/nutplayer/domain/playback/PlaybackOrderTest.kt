package com.mixednuts.nutplayer.domain.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * 再生順の組み立て（docs/adr/0019・0063）。
 *
 * **取りこぼしが一番怖い。** 順を組み直すたびに曲が消えたり重複したりすると、
 * 流しっぱなしで聴いている本人には気づけない。
 */
class PlaybackOrderTest {

    private fun orders(seed: Int) = PlaybackOrder(Random(seed))

    @Test
    fun `順再生は選んだ曲から末尾まで行き、先頭へ回る`() {
        val order = orders(1).startingAt(size = 5, startIndex = 2, shuffled = false)

        assertEquals(listOf(2, 3, 4, 0, 1), order)
    }

    @Test
    fun `シャッフルでも選んだ曲が先頭に来る`() {
        val order = orders(1).startingAt(size = 8, startIndex = 5, shuffled = true)

        assertEquals(5, order.first())
        assertEquals((0 until 8).toSet(), order.toSet())
    }

    @Test
    fun `次の周は直前の曲を先頭に置かない`() {
        val playbackOrder = orders(7)

        // 何度引いても先頭に来ない。1回だけでは「たまたま」と区別が付かない。
        repeat(200) {
            val order = playbackOrder.nextPass(size = 5, avoidFirst = 3)
            assertNotEquals(3, order.first())
        }
    }

    @Test
    fun `次の周も曲を取りこぼさない`() {
        val playbackOrder = orders(11)

        repeat(200) {
            val order = playbackOrder.nextPass(size = 22, avoidFirst = 21)

            assertEquals(22, order.size)
            assertEquals((0 until 22).toSet(), order.toSet())
        }
    }

    @Test
    fun `2曲なら必ずもう一方から始まる`() {
        val playbackOrder = orders(3)

        repeat(50) {
            assertEquals(listOf(1, 0), playbackOrder.nextPass(size = 2, avoidFirst = 0))
        }
    }

    @Test
    fun `1曲しか無ければ避けようが無いのでそのまま返す`() {
        assertEquals(listOf(0), orders(5).nextPass(size = 1, avoidFirst = 0))
    }

    @Test
    fun `次の周は前の周と同じ並びになりにくい`() {
        val playbackOrder = orders(13)
        val first = playbackOrder.nextPass(size = 10, avoidFirst = 0)

        // 「必ず違う」とは言えない（偶然一致しうる）ので、**続けて引いて確かめる**。
        val repeated = (1..20).count { playbackOrder.nextPass(size = 10, avoidFirst = 0) == first }

        assertTrue("同じ並びが $repeated 回出た", repeated <= 1)
    }
}
