package com.mixednuts.nutplayer.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 「配下が1組かどうか」の判定は Series に一本化してある。
 * 画面と ViewModel の両方に同じ条件を書かないための担保（docs/adr/0011）。
 */
class SeriesTest {

    private fun series(artistCount: Int) = Series(
        name = SeriesName("ラブライブ"),
        albumCount = 3,
        trackCount = 20,
        artistCount = artistCount,
        representativeArtist = ArtistName("Aqours"),
    )

    @Test
    fun `1組だけなら soleArtist は代表アーティスト`() {
        assertEquals(ArtistName("Aqours"), series(artistCount = 1).soleArtist)
    }

    @Test
    fun `2組以上なら soleArtist は null`() {
        assertNull(series(artistCount = 2).soleArtist)
        assertNull(series(artistCount = 10).soleArtist)
    }
}
