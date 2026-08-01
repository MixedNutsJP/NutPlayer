package com.mixednuts.nutplayer.data.remote.mapper

import com.mixednuts.nutplayer.data.local.entity.TrackEntity
import com.mixednuts.nutplayer.data.remote.dto.TrackDto
import com.mixednuts.nutplayer.domain.text.TextNormalizer
import javax.inject.Inject

/**
 * DTO を直接 Entity へ写す。同期経路では domain を経由する必要がないため。
 * 副作用を持たないので単体テストできる。
 */
class TrackDtoMapper @Inject constructor() {

    fun toEntity(dto: TrackDto): TrackEntity {
        val artist = dto.artist.orEmpty()
        return TrackEntity(
            id = dto.id,
            title = dto.title,
            artist = artist,
            albumId = dto.albumId,
            album = dto.album,
            albumArtist = dto.albumArtist,
            series = dto.series,
            discNumber = dto.discNumber,
            trackNumber = dto.trackNumber,
            year = dto.year,
            durationSeconds = dto.durationSeconds,
            codec = dto.codec,
            sampleRateHz = dto.sampleRateHz,
            bitDepth = dto.bitDepth,
            channels = dto.channels,
            bitrateKbps = dto.bitrateKbps,
            hasArtwork = dto.hasArtwork,
            relativePath = dto.relativePath,
            titleNormalized = TextNormalizer.normalize(dto.title),
            albumNormalized = TextNormalizer.normalize(dto.album),
            artistNormalized = TextNormalizer.normalize(dto.albumArtist),
        )
    }

    fun toEntities(dtos: List<TrackDto>): List<TrackEntity> = dtos.map(::toEntity)
}
