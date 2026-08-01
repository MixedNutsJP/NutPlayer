package com.mixednuts.nutplayer.playback.effect.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputLimiterTest {

    private val limiter = OutputLimiter().apply { configure(44_100) }

    @Test
    fun `天井以下では何もしない`() {
        repeat(1_000) {
            assertEquals(1f, limiter.nextGain(0.5f), 0f)
        }
    }

    @Test
    fun `超え続けている間はゲインを保つ`() {
        repeat(44_100) { limiter.nextGain(2f) }

        // 天井 0.95 / 2.0 = 0.475。
        assertEquals(0.475f, limiter.nextGain(2f), 0.001f)
    }

    @Test
    fun `1周期の中でゲインが動かない`() {
        // ここが揺れると、それ自体が歪みになる。
        // 検波方式を3回作り直した経緯は OutputLimiter の KDoc を参照。
        // 1 kHz の正弦を模し、44 サンプル周期で山と谷を与える。
        repeat(4_410) { index -> limiter.nextGain(if (index % 44 == 0) 2f else 0f) }

        val gains = (0 until 44).map { index ->
            limiter.nextGain(if (index % 44 == 0) 2f else 0f)
        }

        assertEquals("山から山までゲインが動いた", gains.max(), gains.min(), 1e-6f)
    }

    @Test
    fun `静かになれば徐々に戻る`() {
        repeat(1_000) { limiter.nextGain(4f) }

        // 1 秒（release の 6 倍以上）でほぼ 1.0 へ。
        val recovered = (0 until 44_100).fold(1f) { _, _ -> limiter.nextGain(0f) }

        assertEquals(1f, recovered, 0.01f)
    }

    @Test
    fun `リセットでゲインが戻る`() {
        repeat(1_000) { limiter.nextGain(4f) }
        limiter.reset()

        assertEquals(1f, limiter.nextGain(0.1f), 0f)
    }
}
