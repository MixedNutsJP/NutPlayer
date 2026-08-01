package com.mixednuts.nutplayer.ui.screen.player

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 実測した端末の値で境界を固定する。
 *
 * レイアウトそのものは JVM で検証できない（Compose を描画しない方針）。
 * ここで固めるのは**どちらの配置を選ぶか**だけで、
 * 配置の正しさは実機の受け入れ条件に回す（docs/adr/0020）。
 */
class PlayerLayoutTest {

    @Test
    fun `Flip6 のカバー画面は横並びになる`() {
        // 748 x 720 px @ 340dpi → 352 x 339 dp。今回の対応の起点。
        assertEquals(PlayerLayout.SHORT, PlayerLayout.of(339))
    }

    @Test
    fun `Fold6 のカバー画面は縦積みのまま`() {
        // 968 x 2376 px @ 440dpi → 352 x 864 dp。
        // **幅は Flip6 カバーと同じ 352dp。** 幅で分岐していたらここが巻き添えになる。
        assertEquals(PlayerLayout.TALL, PlayerLayout.of(864))
    }

    @Test
    fun `Flip6 のメイン画面は縦積みのまま`() {
        // 1080 x 2640 px @ 480dpi → 360 x 880 dp。
        assertEquals(PlayerLayout.TALL, PlayerLayout.of(880))
    }

    @Test
    fun `境界は 480dp`() {
        assertEquals(PlayerLayout.SHORT, PlayerLayout.of(PlayerLayout.SHORT_MAX_HEIGHT_DP - 1))
        assertEquals(PlayerLayout.TALL, PlayerLayout.of(PlayerLayout.SHORT_MAX_HEIGHT_DP))
        assertEquals(480, PlayerLayout.SHORT_MAX_HEIGHT_DP)
    }

    @Test
    fun `0 や負値でも例外を投げず狭い側に倒れる`() {
        // heightDp は OS 由来。測定前の 0 が来ても落とさない。
        // 操作が届かないより、詰めて出す方が安全。
        assertEquals(PlayerLayout.SHORT, PlayerLayout.of(0))
        assertEquals(PlayerLayout.SHORT, PlayerLayout.of(-1))
        assertEquals(PlayerLayout.SHORT, PlayerLayout.of(Int.MIN_VALUE))
    }

    @Test
    fun `極端に大きい値でも縦積みになる`() {
        assertEquals(PlayerLayout.TALL, PlayerLayout.of(Int.MAX_VALUE))
    }

    @Test
    fun `値は2つだけ`() {
        // 増やすときは PlayerScreen の when が網羅性で漏れを教える。
        assertEquals(listOf(PlayerLayout.TALL, PlayerLayout.SHORT), PlayerLayout.entries)
    }
}
