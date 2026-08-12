package com.mixednuts.nutplayer.desktop.ui.playlist

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 掴んで動かしたときの行き先（docs/adr/0055 の追記）。
 *
 * **1行ずれる罠を固定する。** 画面のまま持っていると目で確かめるしかない。
 */
class DragReorderTest {

    @Test
    fun `動かさなければその場`() {
        assertEquals(3, DragReorder.targetIndex(from = 3, offsetPx = 0f, rowHeightPx = 40f, count = 10))
    }

    @Test
    fun `半分を超えたら隣へ`() {
        // 見た目（隣の行の中心を越えた）と一致させる。
        assertEquals(3, DragReorder.targetIndex(from = 3, offsetPx = 19f, rowHeightPx = 40f, count = 10))
        assertEquals(4, DragReorder.targetIndex(from = 3, offsetPx = 21f, rowHeightPx = 40f, count = 10))
        assertEquals(2, DragReorder.targetIndex(from = 3, offsetPx = -21f, rowHeightPx = 40f, count = 10))
    }

    @Test
    fun `何行ぶんでも動く`() {
        assertEquals(7, DragReorder.targetIndex(from = 3, offsetPx = 160f, rowHeightPx = 40f, count = 10))
        assertEquals(0, DragReorder.targetIndex(from = 3, offsetPx = -120f, rowHeightPx = 40f, count = 10))
    }

    @Test
    fun `一覧の外へは出さない`() {
        // **端で消えたように見せない。**
        assertEquals(9, DragReorder.targetIndex(from = 3, offsetPx = 4000f, rowHeightPx = 40f, count = 10))
        assertEquals(0, DragReorder.targetIndex(from = 3, offsetPx = -4000f, rowHeightPx = 40f, count = 10))
    }

    @Test
    fun `高さが取れていなければ動かさない`() {
        // 0 で割ると行き先が跳ぶ。測れるまでは何もしないほうがよい。
        assertEquals(3, DragReorder.targetIndex(from = 3, offsetPx = 100f, rowHeightPx = 0f, count = 10))
    }

    @Test
    fun `空の一覧でも落ちない`() {
        assertEquals(0, DragReorder.targetIndex(from = 0, offsetPx = 100f, rowHeightPx = 40f, count = 0))
    }
}
