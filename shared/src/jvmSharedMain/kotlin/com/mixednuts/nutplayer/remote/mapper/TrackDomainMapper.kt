package com.mixednuts.nutplayer.remote.mapper

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.model.AudioQuality
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.remote.dto.TrackDto
import javax.inject.Inject

/**
 * DTO を **domain の [Track] へ直接**写す（docs/adr/0042）。
 *
 * Android 版は DTO → Room の Entity → domain と2段で写す。
 * 同期経路で 1,000 件を扱うため、中間表現を挟まないのが意図的な設計だった
 * （`data/local/mapper/TrackDtoMapper`）。
 *
 * **Windows 版は Room を持たない**ので、Entity を経由する意味がない。
 * こちらは DTO から直接 domain を起こす。
 */
class TrackDomainMapper @Inject constructor() {

    fun toDomain(dto: TrackDto): Track = Track(
        id = TrackId(dto.id),
        title = dto.title,
        // artist は null 可（docs/04-api-design.md）。空文字に落として扱いを1つにする。
        artist = dto.artist.orEmpty(),
        albumId = AlbumId(dto.albumId),
        albumTitle = dto.album,
        albumArtist = ArtistName(dto.albumArtist),
        series = dto.series,
        discNumber = dto.discNumber,
        trackNumber = dto.trackNumber,
        durationSeconds = dto.durationSeconds,
        quality = AudioQuality(
            codec = AudioCodec.fromTag(dto.codec),
            sampleRateHz = dto.sampleRateHz,
            bitDepth = dto.bitDepth,
            channels = dto.channels,
            bitrateKbps = dto.bitrateKbps,
        ),
        hasArtwork = dto.hasArtwork,
        relativePath = dto.relativePath,
    )

    fun toDomain(dtos: List<TrackDto>): List<Track> = dtos.map(::toDomain)
}
