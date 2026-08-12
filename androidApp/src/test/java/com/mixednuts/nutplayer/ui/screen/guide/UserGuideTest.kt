package com.mixednuts.nutplayer.ui.screen.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 使い方の中身。
 *
 * 画面から切り離してあるので端末なしで検査できる。
 * **空欄や見出しの重複は画面を開くまで気づけない**ため、ここで弾く。
 */
class UserGuideTest {

    @Test
    fun `見出しも本文も空でない`() {
        UserGuide.sections.forEach { section ->
            assertTrue("見出しが空", section.title.isNotBlank())
            assertTrue("本文が空: ${section.title}", section.body.isNotBlank())
        }
    }

    @Test
    fun `見出しが重複しない`() {
        val titles = UserGuide.sections.map(GuideSection::title)
        assertEquals(titles.size, titles.distinct().size)
    }

    @Test
    fun `項目がある`() {
        assertTrue(UserGuide.sections.isNotEmpty())
    }

    /**
     * `trimIndent()` の掛け忘れを拾う。ソースの字下げが残ると画面で不揃いに見える。
     *
     * **見るのは半角の空白とタブだけ。** 全角空白（U+3000）は
     * 「うまくいかないとき」の見出しと説明を分けるために意図して使っており、
     * `trimStart()` で一緒に弾くと本来の誤りと区別できなくなる。
     */
    @Test
    fun `本文の各行が半角の字下げで始まらない`() {
        UserGuide.sections.forEach { section ->
            section.body.lines().forEach { line ->
                assertTrue(
                    "字下げが残っている: ${section.title} / $line",
                    !line.startsWith(" ") && !line.startsWith("\t"),
                )
            }
        }
    }
}
