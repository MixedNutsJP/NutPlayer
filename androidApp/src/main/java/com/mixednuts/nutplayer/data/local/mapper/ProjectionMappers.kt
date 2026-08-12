package com.mixednuts.nutplayer.data.local.mapper

import com.mixednuts.nutplayer.data.local.dao.AlbumProjection
import com.mixednuts.nutplayer.data.local.dao.ArtistProjection
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.Artist
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.model.AudioQuality
import javax.inject.Inject

class AlbumProjectionMapper @Inject constructor() {

    fun toDomain(projection: AlbumProjection): Album = Album(
        id = AlbumId(projection.albumId),
        title = projection.album,
        albumArtist = ArtistName(projection.albumArtist),
        series = projection.series,
        year = projection.year,
        trackCount = projection.trackCount,
        discCount = projection.discCount,
        hasArtwork = projection.hasArtwork,
        // HR 判定は AudioQuality に一本化する。ここで閾値を再実装しない。
        isHighResolution = AudioQuality(
            codec = AudioCodec.UNKNOWN,
            sampleRateHz = projection.maxSampleRate,
            bitDepth = projection.maxBitDepth,
            channels = 2,
            bitrateKbps = null,
        ).isHighResolution,
    )

    fun toDomain(projections: List<AlbumProjection>): List<Album> = projections.map(::toDomain)
}

class ArtistProjectionMapper @Inject constructor() {

    fun toDomain(projection: ArtistProjection): Artist = Artist(
        name = ArtistName(projection.albumArtist),
        series = projection.series,
        albumCount = projection.albumCount,
        trackCount = projection.trackCount,
    )

    fun toDomain(projections: List<ArtistProjection>): List<Artist> = projections.map(::toDomain)
}

