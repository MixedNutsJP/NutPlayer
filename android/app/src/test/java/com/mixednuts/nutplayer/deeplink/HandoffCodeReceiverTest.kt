package com.mixednuts.nutplayer.deeplink

import com.mixednuts.nutplayer.domain.auth.HandoffCode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * コードの受け渡し。
 *
 * **一回性がこの機能の核**（2回目の交換は必ず 401 になる。docs/adr/0021 決定1）。
 * 型で保証している性質なので、崩れたら気づけるようテストで固定する。
 */
class HandoffCodeReceiverTest {

    @Test
    fun `購読より先に届いた分を取りこぼさない`() = runTest {
        val receiver = HandoffCodeReceiver()

        // 起動直後は onCreate が setContent より先に走るため、この順序になる。
        receiver.offer(HandoffCode("abc123"))

        assertEquals("abc123", receiver.codes.first().value)
    }

    @Test
    fun `一度受け取ったコードは二度と流れてこない`() = runTest {
        val receiver = HandoffCodeReceiver()
        receiver.offer(HandoffCode("abc123"))

        assertEquals("abc123", receiver.codes.first().value)

        val second = withTimeoutOrNull(TIMEOUT_MS) { receiver.codes.first() }

        assertNull(second)
    }

    /** 古いコードは寿命5分。取っておく意味が無いので新しい方を残す。 */
    @Test
    fun `購読前に2件届いたら新しい方だけが残る`() = runTest {
        val receiver = HandoffCodeReceiver()
        receiver.offer(HandoffCode("old"))
        receiver.offer(HandoffCode("new"))

        assertEquals("new", receiver.codes.first().value)

        val third = withTimeoutOrNull(TIMEOUT_MS) { receiver.codes.first() }

        assertNull(third)
    }

    @Test
    fun `続けて届いたコードは順に受け取れる`() = runTest {
        val receiver = HandoffCodeReceiver()
        receiver.offer(HandoffCode("first"))

        assertEquals("first", receiver.codes.first().value)

        receiver.offer(HandoffCode("second"))

        assertEquals("second", receiver.codes.first().value)
    }

    @Test
    fun `何も届いていなければ何も流れない`() = runTest {
        val receiver = HandoffCodeReceiver()

        val received = withTimeoutOrNull(TIMEOUT_MS) {
            receiver.codes.take(1).toList()
        }

        assertNull(received)
    }

    private companion object {
        /** runTest の仮想時間で進むため、実時間では待たない。 */
        const val TIMEOUT_MS = 1_000L
    }
}
