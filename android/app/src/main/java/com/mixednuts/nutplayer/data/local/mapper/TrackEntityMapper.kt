package com.mixednuts.nutplayer.data.local.mapper

import com.mixednuts.nutplayer.data.local.entity.TrackEntity
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.model.AudioQuality
import com.mixednuts.nutplayer.domain.model.SeriesName
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import javax.inject.Inject

class TrackEntityMapper @Inject constructor() {

    fun toDomain(entity: TrackEntity): Track = Track(
        id = TrackId(entity.id),
        title = entity.title,
        artist = entity.artist,
        albumId = AlbumId(entity.albumId),
        albumTitle = entity.album,
        albumArtist = ArtistName(entity.albumArtist),
        series = SeriesName(entity.series),
        discNumber = entity.discNumber,
        trackNumber = entity.trackNumber,
        durationSeconds = entity.durationSeconds,
        quality = AudioQuality(
            codec = AudioCodec.fromTag(entity.codec),
            sampleRateHz = entity.sampleRateHz,
            bitDepth = entity.bitDepth,
            channels = entity.channels,
            bitrateKbps = entity.bitrateKbps,
        ),
        hasArtwork = entity.hasArtwork,
        relativePath = entity.relativePath,
    )

    fun toDomain(entities: List<TrackEntity>): List<Track> = entities.map(::toDomain)
}
