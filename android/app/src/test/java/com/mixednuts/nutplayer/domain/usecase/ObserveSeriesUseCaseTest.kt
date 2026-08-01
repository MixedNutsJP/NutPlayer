package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.data.fake.FakeLibraryRepository
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.Series
import com.mixednuts.nutplayer.domain.model.SeriesName
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ObserveSeriesUseCaseTest {

    private val library = FakeLibraryRepository()
    private val observeSeries = ObserveSeriesUseCase(library)

    @Test
    fun `シリーズ名の順に並ぶ`() = runTest {
        val names = observeSeries().first().map { it.name.value }

        assertEquals(names.sorted(), names)
    }

    @Test
    fun `複数アーティストのシリーズは soleArtist を出さない`() = runTest {
        val lovelive = observeSeries().first().first { it.name == SeriesName("ラブライブ") }

        assertEquals(2, lovelive.artistCount)
        assertEquals(2, lovelive.albumCount)
        assertEquals(4, lovelive.trackCount)
        assertNull(lovelive.soleArtist)
    }

    @Test
    fun `単一アーティストのシリーズは soleArtist を出す`() = runTest {
        val yuzu = observeSeries().first().first { it.name == SeriesName("ゆず") }

        assertEquals(1, yuzu.artistCount)
        assertEquals(2, yuzu.albumCount)
        assertEquals(3, yuzu.trackCount)
        assertEquals(ArtistName("ゆず"), yuzu.soleArtist)
    }

    @Test
    fun `キャッシュを破棄すると空になる`() = runTest {
        library.clearCache()

        assertEquals(emptyList<Series>(), observeSeries().first())
    }
}
