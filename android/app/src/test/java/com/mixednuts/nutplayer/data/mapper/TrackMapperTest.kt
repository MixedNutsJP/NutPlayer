package com.mixednuts.nutplayer.data.mapper

import com.mixednuts.nutplayer.data.local.dao.AlbumProjection
import com.mixednuts.nutplayer.data.local.mapper.AlbumProjectionMapper
import com.mixednuts.nutplayer.data.local.mapper.TrackEntityMapper
import com.mixednuts.nutplayer.data.remote.dto.TrackDto
import com.mixednuts.nutplayer.data.remote.mapper.TrackDtoMapper
import com.mixednuts.nutplayer.domain.model.AudioCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DTO → Entity → Domain の一貫性。Mapper は副作用を持たないため端末不要で検証できる。 */
class TrackMapperTest {

    private val dtoMapper = TrackDtoMapper()
    private val entityMapper = TrackEntityMapper()
    private val albumMapper = AlbumProjectionMapper()

    private fun dto(
        artist: String? = "けやき坂46",
        sampleRate: Int = 96_000,
        bitDepth: Int? = 24,
    ) = TrackDto(
        id = 1,
        title = "ひらがなけやき",
        artist = artist,
        albumId = "3f2a1c9e5b7d4a10",
        album = "真っ白なものは汚したくなる (Complete Edition)",
        albumArtist = "欅坂46",
        series = "欅坂46",
        discNumber = 1,
        trackNumber = 7,
        year = 2017,
        durationSeconds = 284.3,
        codec = "flac",
        sampleRateHz = sampleRate,
        bitDepth = bitDepth,
        channels = 2,
        bitrateKbps = 2810,
        hasArtwork = true,
    )

    @Test
    fun `DTO から Entity へ主要項目が写る`() {
        val entity = dtoMapper.toEntity(dto())

        assertEquals(1L, entity.id)
        assertEquals("ひらがなけやき", entity.title)
        assertEquals("けやき坂46", entity.artist)
        assertEquals("欅坂46", entity.albumArtist)
        assertEquals("3f2a1c9e5b7d4a10", entity.albumId)
        assertEquals(96_000, entity.sampleRateHz)
        assertEquals(24, entity.bitDepth)
    }

    @Test
    fun `正規化列がサーバと同じ規則で作られる`() {
        val entity = dtoMapper.toEntity(dto())
        assertEquals("ひらがなけやき", entity.titleNormalized)
        // 集約キーである album_artist を正規化する。実演者ではない。
        assertEquals("欅坂46", entity.artistNormalized)
    }

    @Test
    fun `artist が null なら空文字にする`() {
        val entity = dtoMapper.toEntity(dto(artist = null))
        assertEquals("", entity.artist)
    }

    @Test
    fun `Entity から Domain へ変換すると value class が付く`() {
        val track = entityMapper.toDomain(dtoMapper.toEntity(dto()))

        assertEquals(1L, track.id.value)
        assertEquals("欅坂46", track.albumArtist.value)
        assertEquals("3f2a1c9e5b7d4a10", track.albumId.value)
        assertEquals(AudioCodec.FLAC, track.quality.codec)
        assertTrue(track.quality.isHighResolution)
    }

    @Test
    fun `MP3 は bitDepth が null のまま写る`() {
        val track = entityMapper.toDomain(dtoMapper.toEntity(dto(sampleRate = 44_100, bitDepth = null)))
        assertEquals(null, track.quality.bitDepth)
        assertFalse(track.quality.isHighResolution)
    }

    @Test
    fun `アルバム射影の HR 判定は AudioQuality に委譲される`() {
        val album = albumMapper.toDomain(
            AlbumProjection(
                albumId = "a",
                album = "album",
                albumArtist = "artist",
                series = "series",
                year = 2017,
                trackCount = 15,
                discCount = 2,
                hasArtwork = true,
                maxSampleRate = 48_000,
                maxBitDepth = 24,
            ),
        )
        // 48kHz/24bit は HR。閾値をここで再実装していないことの確認でもある。
        assertTrue(album.isHighResolution)
        assertEquals(15, album.trackCount)
        assertEquals(2, album.discCount)
    }
}
