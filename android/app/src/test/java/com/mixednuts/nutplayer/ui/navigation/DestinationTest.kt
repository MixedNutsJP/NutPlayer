package com.mixednuts.nutplayer.ui.navigation

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.SeriesName
import org.junit.Assert.assertEquals
import org.junit.Test

class DestinationTest {

    @Test
    fun `スラッシュを含む値でも route のセグメントが割れない`() {
        val route = Destination.SeriesDetail(SeriesName("V.A. / Various")).route

        // "series/{series}" の形を保つ = スラッシュはちょうど1つ。
        assertEquals(1, route.count { it == '/' })
        assertEquals("series", route.substringBefore('/'))
    }

    @Test
    fun `アーティスト名の route が復号できる`() {
        val name = ArtistName("μ's")
        val encoded = Destination.ArtistDetail(name).route.substringAfter('/')

        assertEquals(name.value, RouteArgumentCodec.decode(encoded))
    }

    @Test
    fun `アルバム ID の route が復号できる`() {
        val id = AlbumId("a8d80f25e9f0a27d")
        val encoded = Destination.AlbumDetail(id).route.substringAfter('/')

        assertEquals(id.value, RouteArgumentCodec.decode(encoded))
    }

    @Test
    fun `引数付きの route が PATTERN と同じセグメント数になる`() {
        val cases = listOf(
            Destination.SeriesDetail(SeriesName("ラブライブ")).route to Destination.SeriesDetail.PATTERN,
            Destination.ArtistDetail(ArtistName("μ's")).route to Destination.ArtistDetail.PATTERN,
            Destination.AlbumDetail(AlbumId("abc")).route to Destination.AlbumDetail.PATTERN,
        )
        cases.forEach { (route, pattern) ->
            assertEquals(
                "route と PATTERN のセグメント数が一致しない: $route / $pattern",
                pattern.split('/').size,
                route.split('/').size,
            )
        }
    }
}
