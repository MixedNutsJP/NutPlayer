package com.mixednuts.nutplayer.desktop.image

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.CoverSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * ジャケットの覚え方（docs/adr/0062 決定6）。
 *
 * 中身を `String` で確かめられるのは [CoverMemory] が型を決めていないため。
 * **skiko を起こさずに押し出しの規則だけを見る。**
 */
class CoverMemoryTest {

    @Test
    fun `入れたものを引ける`() {
        val memory = CoverMemory<String>(capacity = 2)
        memory.put(key("a"), "A")

        assertEquals("A", memory[key("a")])
    }

    @Test
    fun `大きさが違えば別物として持つ`() {
        val memory = CoverMemory<String>(capacity = 2)
        memory.put(CoverKey(AlbumId("a"), CoverSize.THUMBNAIL), "小")
        memory.put(CoverKey(AlbumId("a"), CoverSize.FULL), "大")

        // 混ぜると、一覧向けの 128 を面に引き伸ばして出すことになる。
        assertEquals("小", memory[CoverKey(AlbumId("a"), CoverSize.THUMBNAIL)])
        assertEquals("大", memory[CoverKey(AlbumId("a"), CoverSize.FULL)])
    }

    @Test
    fun `上限を超えたら入れた順に捨てる`() {
        val memory = CoverMemory<String>(capacity = 2)
        memory.put(key("a"), "A")
        memory.put(key("b"), "B")
        memory.put(key("c"), "C")

        assertEquals(2, memory.size)
        assertNull(memory[key("a")])
        assertEquals("B", memory[key("b")])
        assertEquals("C", memory[key("c")])
    }

    @Test
    fun `引いただけでは順番が変わらない`() {
        val memory = CoverMemory<String>(capacity = 2)
        memory.put(key("a"), "A")
        memory.put(key("b"), "B")

        // `a` を引いても延命しない。**読み出しが書き換えにならない**ことの確認。
        memory[key("a")]
        memory.put(key("c"), "C")

        assertNull(memory[key("a")])
    }

    @Test
    fun `同じ鍵で上書きしても数は増えない`() {
        val memory = CoverMemory<String>(capacity = 2)
        memory.put(key("a"), "A")
        memory.put(key("a"), "A2")

        assertEquals(1, memory.size)
        assertEquals("A2", memory[key("a")])
    }

    private fun key(album: String): CoverKey = CoverKey(AlbumId(album), CoverSize.THUMBNAIL)
}
