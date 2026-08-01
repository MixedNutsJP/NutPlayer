package com.mixednuts.nutplayer.domain.playlist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * 並べ替えの添字。**ドラッグ&ドロップの見た目と一致すること**を固定する。
 *
 * 後方へ動かすとき「取り除いた後の添字」で考えると1つずれる。
 * その罠をここに閉じ込めてあるので、UI と DAO の両方が同じ規則で動く。
 */
class ReorderTest {

    private val items = listOf("a", "b", "c", "d", "e")

    @Test
    fun `前へ動かす`() {
        assertEquals(listOf("c", "a", "b", "d", "e"), moveItem(items, from = 2, to = 0))
    }

    @Test
    fun `後ろへ動かす`() {
        // b を 3 番目へ。取り除いた後の添字で考えると a,c,d,e の 3 の位置。
        assertEquals(listOf("a", "c", "d", "b", "e"), moveItem(items, from = 1, to = 3))
    }

    @Test
    fun `末尾へ動かす`() {
        assertEquals(listOf("b", "c", "d", "e", "a"), moveItem(items, from = 0, to = 4))
    }

    @Test
    fun `先頭へ動かす`() {
        assertEquals(listOf("e", "a", "b", "c", "d"), moveItem(items, from = 4, to = 0))
    }

    @Test
    fun `同じ位置なら何もしない`() {
        assertSame(items, moveItem(items, from = 2, to = 2))
    }

    @Test
    fun `隣へ動かす`() {
        assertEquals(listOf("b", "a", "c", "d", "e"), moveItem(items, from = 0, to = 1))
        assertEquals(listOf("b", "a", "c", "d", "e"), moveItem(items, from = 1, to = 0))
    }

    @Test
    fun `範囲外の from は無視する`() {
        assertSame(items, moveItem(items, from = 9, to = 0))
        assertSame(items, moveItem(items, from = -1, to = 0))
    }

    @Test
    fun `範囲外の to は端に丸める`() {
        assertEquals(listOf("b", "c", "d", "e", "a"), moveItem(items, from = 0, to = 99))
        assertEquals(listOf("e", "a", "b", "c", "d"), moveItem(items, from = 4, to = -5))
    }

    @Test
    fun `要素数が保たれる`() {
        (0..4).forEach { from ->
            (0..4).forEach { to ->
                val moved = moveItem(items, from, to)
                assertEquals("from=$from to=$to", items.size, moved.size)
                assertEquals("from=$from to=$to で要素が失われた", items.toSet(), moved.toSet())
            }
        }
    }

    @Test
    fun `空のリストでも落ちない`() {
        assertEquals(emptyList<String>(), moveItem(emptyList<String>(), from = 0, to = 0))
    }
}
