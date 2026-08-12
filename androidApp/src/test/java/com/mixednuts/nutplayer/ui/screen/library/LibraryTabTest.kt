package com.mixednuts.nutplayer.ui.screen.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryTabTest {

    @Test
    fun `宣言順がそのままタブの表示順になる`() {
        // TabRow に tab.ordinal を渡しているため、順序は仕様であって偶然ではない。
        assertEquals(
            listOf(
                LibraryTab.ARTISTS,
                LibraryTab.ALBUMS,
                LibraryTab.FOLDERS,
                LibraryTab.PLAYLISTS,
            ),
            LibraryTab.entries,
        )
    }

    @Test
    fun `すべてのタブにラベルがある`() {
        LibraryTab.entries.forEach { tab ->
            assertTrue("${tab.name} にラベルが無い", tab.label.isNotBlank())
        }
    }
}
