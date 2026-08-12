package com.mixednuts.nutplayer.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 実測した端末の値で境界を固定する。
 *
 * レイアウトそのものは JVM で検証できない（Compose を描画しない方針）。
 * ここで固めるのは**どちらの区分になるか**だけで、
 * 配置の正しさは実機の受け入れ条件に回す（docs/adr/0020）。
 */
class ScreenHeightClassTest {

    @Test
    fun `Flip6 のカバー画面は COMPACT`() {
        // 748 x 720 px @ 340dpi → 352 x 339 dp。今回の対応の起点。
        assertEquals(ScreenHeightClass.COMPACT, ScreenHeightClass.of(339))
    }

    @Test
    fun `Fold6 のカバー画面は REGULAR`() {
        // 968 x 2376 px → 352 x 864 dp。
        // **幅は Flip6 カバーと同じ 352dp。** 幅で分岐していたらここが巻き添えになる。
        assertEquals(ScreenHeightClass.REGULAR, ScreenHeightClass.of(864))
    }

    @Test
    fun `Flip6 のメイン画面は REGULAR`() {
        // 1080 x 2640 px @ 480dpi → 360 x 880 dp。
        assertEquals(ScreenHeightClass.REGULAR, ScreenHeightClass.of(880))
    }

    @Test
    fun `境界は 480dp`() {
        val boundary = ScreenHeightClass.COMPACT_MAX_HEIGHT_DP
        assertEquals(ScreenHeightClass.COMPACT, ScreenHeightClass.of(boundary - 1))
        assertEquals(ScreenHeightClass.REGULAR, ScreenHeightClass.of(boundary))
        assertEquals(480, boundary)
    }

    @Test
    fun `0 や負値でも例外を投げず狭い側に倒れる`() {
        // heightDp は OS 由来。測定前の 0 が来ても落とさない。
        // 操作が届かないより、詰めて出す方が安全。
        assertEquals(ScreenHeightClass.COMPACT, ScreenHeightClass.of(0))
        assertEquals(ScreenHeightClass.COMPACT, ScreenHeightClass.of(-1))
        assertEquals(ScreenHeightClass.COMPACT, ScreenHeightClass.of(Int.MIN_VALUE))
    }

    @Test
    fun `極端に大きい値でも REGULAR になる`() {
        assertEquals(ScreenHeightClass.REGULAR, ScreenHeightClass.of(Int.MAX_VALUE))
    }

    @Test
    fun `値は2つだけ`() {
        // 増やすときは各画面の when が網羅性で漏れを教える。
        assertEquals(
            listOf(ScreenHeightClass.REGULAR, ScreenHeightClass.COMPACT),
            ScreenHeightClass.entries,
        )
    }
}
