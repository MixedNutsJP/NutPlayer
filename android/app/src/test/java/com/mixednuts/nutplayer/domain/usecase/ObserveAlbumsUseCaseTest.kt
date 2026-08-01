package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.data.fake.FakeLibraryRepository
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumFilter
import com.mixednuts.nutplayer.domain.model.ArtistName
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ObserveAlbumsUseCaseTest {

    private val library = FakeLibraryRepository()
    private val observeAlbums = ObserveAlbumsUseCase(library)

    @Test
    fun `既定では全アルバムを返す`() = runTest {
        val all = observeAlbums().first()

        // 各アーティストで絞った結果の合計と一致すること。
        // 件数を直書きするとサンプル追加のたびに壊れるため、関係で固定する。
        val byArtist = all.map { it.albumArtist }.distinct()
            .flatMap { observeAlbums(AlbumFilter.ByArtist(it)).first() }

        assertEquals(all.size, byArtist.size)
        assertEquals(all.toSet(), byArtist.toSet())
    }

    @Test
    fun `アーティストで絞ると本人のアルバムだけになる`() = runTest {
        val albums = observeAlbums(AlbumFilter.ByArtist(ArtistName("μ's"))).first()

        assertEquals(1, albums.size)
        assertTrue(albums.all { it.albumArtist == ArtistName("μ's") })
    }

}
