package com.mixednuts.nutplayer.ui.component

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ドラッグ量から移動先を決める規則。
 *
 * **半分を超えたら1つ進む**丸め方にしてある。切り捨てにすると
 * 「1つ下へ動かしたつもりが動かない」という体感になる。
 */
class ReorderableColumnTest {

    private val rowHeight = 100

    @Test
    fun `動かさなければ元の位置`() {
        assertEquals(3, targetIndexOf(from = 3, offsetY = 0f, rowHeight, itemCount = 10))
    }

    @Test
    fun `半分を超えたら1つ進む`() {
        assertEquals(3, targetIndexOf(from = 3, offsetY = 49f, rowHeight, itemCount = 10))
        assertEquals(4, targetIndexOf(from = 3, offsetY = 51f, rowHeight, itemCount = 10))
    }

    @Test
    fun `上方向も同じ規則`() {
        assertEquals(3, targetIndexOf(from = 3, offsetY = -49f, rowHeight, itemCount = 10))
        assertEquals(2, targetIndexOf(from = 3, offsetY = -51f, rowHeight, itemCount = 10))
    }

    @Test
    fun `複数行ぶん動かす`() {
        assertEquals(6, targetIndexOf(from = 3, offsetY = 300f, rowHeight, itemCount = 10))
        assertEquals(0, targetIndexOf(from = 3, offsetY = -300f, rowHeight, itemCount = 10))
    }

    @Test
    fun `端を超えたら端で止まる`() {
        assertEquals(9, targetIndexOf(from = 3, offsetY = 9_999f, rowHeight, itemCount = 10))
        assertEquals(0, targetIndexOf(from = 3, offsetY = -9_999f, rowHeight, itemCount = 10))
    }

    @Test
    fun `行の高さが0でも落ちない`() {
        // 画面外の行を掴んだ直後など、実測値が取れない場合の保険。
        assertEquals(3, targetIndexOf(from = 3, offsetY = 500f, rowHeight = 0, itemCount = 10))
    }

    @Test
    fun `空のリストでも落ちない`() {
        assertEquals(0, targetIndexOf(from = 0, offsetY = 100f, rowHeight, itemCount = 0))
    }
}
