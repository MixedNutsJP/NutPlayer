package com.mixednuts.nutplayer.data.local.mapper

import com.mixednuts.nutplayer.data.local.dao.SeriesProjection
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.SeriesName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeriesProjectionMapperTest {

    private val mapper = SeriesProjectionMapper()

    @Test
    fun `複数アーティストの射影を写す`() {
        val domain = mapper.toDomain(
            SeriesProjection(
                series = "ラブライブ",
                representativeArtist = "Aqours",
                artistCount = 10,
                albumCount = 18,
                trackCount = 162,
            ),
        )

        assertEquals(SeriesName("ラブライブ"), domain.name)
        assertEquals(18, domain.albumCount)
        assertEquals(162, domain.trackCount)
        assertEquals(10, domain.artistCount)
        // 代表値はあるが「唯一」ではないので soleArtist は出さない。
        assertNull(domain.soleArtist)
    }

    @Test
    fun `単一アーティストの射影を写す`() {
        val domain = mapper.toDomain(
            SeriesProjection(
                series = "ゆず",
                representativeArtist = "ゆず",
                artistCount = 1,
                albumCount = 21,
                trackCount = 252,
            ),
        )

        assertEquals(ArtistName("ゆず"), domain.soleArtist)
    }
}
