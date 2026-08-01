package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.data.fake.FakeLibraryRepository
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumFilter
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.SeriesName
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

        // 各シリーズで絞った結果の合計と一致すること。
        // 件数を直書きするとサンプル追加のたびに壊れるため、関係で固定する。
        val bySeries = all.map { it.series }.distinct()
            .flatMap { observeAlbums(AlbumFilter.BySeries(it)).first() }

        assertEquals(all.size, bySeries.size)
        assertEquals(all.toSet(), bySeries.toSet())
    }

    @Test
    fun `アーティストで絞ると本人のアルバムだけになる`() = runTest {
        val albums = observeAlbums(AlbumFilter.ByArtist(ArtistName("μ's"))).first()

        assertEquals(1, albums.size)
        assertTrue(albums.all { it.albumArtist == ArtistName("μ's") })
    }

    @Test
    fun `シリーズで絞るとアーティストを跨いで集まる`() = runTest {
        val albums = observeAlbums(AlbumFilter.BySeries(SeriesName("ラブライブ"))).first()

        // フォルダ表示の価値はここ。μ's と Aqours が1画面に並ぶ（docs/adr/0011）。
        assertEquals(
            setOf(ArtistName("μ's"), ArtistName("Aqours")),
            albums.map { it.albumArtist }.toSet(),
        )
    }

    @Test
    fun `存在しないシリーズでは空になる`() = runTest {
        assertEquals(
            emptyList<Album>(),
            observeAlbums(AlbumFilter.BySeries(SeriesName("存在しない"))).first(),
        )
    }
}
