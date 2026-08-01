package com.mixednuts.nutplayer.data.fake

import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumFilter
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.Artist
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.model.AudioQuality
import com.mixednuts.nutplayer.domain.model.Series
import com.mixednuts.nutplayer.domain.model.SeriesName
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.repository.SyncSummary
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * サーバ完成前の先行開発用（docs/adr/0007）。
 *
 * データは実測ライブラリの性質に寄せてある。同一シリーズ配下に複数ユニットが並ぶ形
 * （ラブライブ → μ's / Aqours）と、ハイレゾと通常音源の混在を再現し、
 * 集約ロジックと HR バッジを早期に検証できるようにする。
 */
@Singleton
class FakeLibraryRepository @Inject constructor() : LibraryRepository {

    private val tracks = MutableStateFlow(SampleLibrary.tracks)

    override fun observeSeries(): Flow<List<Series>> = tracks.map { all ->
        all.groupBy { it.series }
            .map { (name, group) ->
                val artists = group.map { it.albumArtist }.distinct()
                Series(
                    name = name,
                    albumCount = group.map { it.albumId }.distinct().size,
                    trackCount = group.size,
                    artistCount = artists.size,
                    // DAO 側の MIN(album_artist) と同じ選び方にする。
                    representativeArtist = artists.minBy { it.value },
                )
            }
            .sortedBy { it.name.value }
    }

    override fun observeArtists(): Flow<List<Artist>> = tracks.map { all ->
        all.groupBy { it.albumArtist }
            .map { (name, group) ->
                Artist(
                    name = name,
                    series = group.first().series,
                    albumCount = group.map { it.albumId }.distinct().size,
                    trackCount = group.size,
                )
            }
            .sortedBy { it.name.value }
    }

    override fun observeAlbums(filter: AlbumFilter): Flow<List<Album>> = tracks.map { all ->
        all.filter { track ->
            when (filter) {
                AlbumFilter.All -> true
                is AlbumFilter.ByArtist -> track.albumArtist == filter.artist
                is AlbumFilter.BySeries -> track.series == filter.series
            }
        }
            .groupBy { it.albumId }
            .map { (id, group) ->
                val head = group.first()
                Album(
                    id = id,
                    title = head.albumTitle,
                    albumArtist = head.albumArtist,
                    series = head.series,
                    year = null,
                    trackCount = group.size,
                    discCount = group.mapNotNull { it.discNumber }.distinct().size.coerceAtLeast(1),
                    hasArtwork = group.any { it.hasArtwork },
                    isHighResolution = group.any { it.quality.isHighResolution },
                )
            }
            .sortedWith(compareBy({ it.albumArtist.value }, { it.title }))
    }

    override fun observeTracks(albumId: AlbumId): Flow<List<Track>> = tracks.map { all ->
        all.filter { it.albumId == albumId }
            .sortedWith(compareBy({ it.discNumber ?: 1 }, { it.trackNumber ?: 0 }))
    }

    override fun observeAllTracks(): Flow<List<Track>> = tracks

    override suspend fun getTrack(id: TrackId): AppResult<Track> {
        val track = tracks.value.firstOrNull { it.id == id }
        return if (track == null) {
            AppResult.Failure(AppError.NotFound("track ${id.value}"))
        } else {
            AppResult.Success(track)
        }
    }

    override suspend fun sync(): AppResult<SyncSummary> =
        AppResult.Success(SyncSummary(updatedCount = tracks.value.size, deletedCount = 0))

    override suspend fun clearCache() {
        tracks.value = emptyList()
    }
}

/**
 * Fake が配るサンプル。**`internal` にしてテストからも使う。**
 * テスト側で別のサンプルを組むと、Fake と食い違ったときに気づけない。
 */
internal object SampleLibrary {

    private fun quality(sampleRate: Int, bitDepth: Int?): AudioQuality = AudioQuality(
        codec = if (bitDepth == null) AudioCodec.MP3 else AudioCodec.FLAC,
        sampleRateHz = sampleRate,
        bitDepth = bitDepth,
        channels = 2,
        bitrateKbps = null,
    )

    private fun track(
        id: Long,
        title: String,
        artist: String,
        albumId: String,
        albumTitle: String,
        albumArtist: String,
        series: String,
        trackNumber: Int,
        sampleRate: Int,
        bitDepth: Int?,
    ): Track = Track(
        id = TrackId(id),
        title = title,
        artist = artist,
        albumId = AlbumId(albumId),
        albumTitle = albumTitle,
        albumArtist = ArtistName(albumArtist),
        series = SeriesName(series),
        discNumber = 1,
        trackNumber = trackNumber,
        durationSeconds = 240.0 + id,
        quality = quality(sampleRate, bitDepth),
        hasArtwork = true,
        // 実データと同じ「シリーズ/アルバム/曲.flac」の形にしておく。
        // 実ライブラリには1〜4階層が混在するが、Fake は代表形だけで足りる。
        relativePath = "$series/$albumTitle/$title.flac",
    )

    val tracks: List<Track> = listOf(
        // 同一シリーズ配下に複数ユニットが並ぶケース。
        track(1, "僕らは今のなかで", "μ's", "lovelive-ms-best", "μ's Best Album Best Live! collection", "μ's", "ラブライブ", 1, 44_100, 16),
        track(2, "Snow halation", "μ's", "lovelive-ms-best", "μ's Best Album Best Live! collection", "μ's", "ラブライブ", 2, 44_100, 16),
        track(3, "青空Jumping Heart", "Aqours", "lovelive-aqours-chronicle", "Aqours CHRONICLE (2015~2017)", "Aqours", "ラブライブ", 1, 96_000, 24),
        track(4, "夏への扉 Never end ver.", "Aqours", "lovelive-aqours-chronicle", "Aqours CHRONICLE (2015~2017)", "Aqours", "ラブライブ", 2, 96_000, 24),
        // 実演者が連名で、集約キーと食い違うケース。
        track(5, "ふわふわ時間", "放課後ティータイム (豊崎愛生, 日笠陽子)", "keion-htt-1", "放課後ティータイム", "放課後ティータイム", "けいおん", 1, 44_100, 16),
        track(6, "わたしの恋はホッチキス", "放課後ティータイム (豊崎愛生, 日笠陽子)", "keion-htt-1", "放課後ティータイム", "放課後ティータイム", "けいおん", 2, 44_100, 16),
        // MP3（bitDepth なし）。
        track(7, "Cagayake! GIRLS", "桜高軽音部", "keion-single-cagayake", "Cagayake! GIRLS", "桜高軽音部", "けいおん", 1, 44_100, null),
        // 48kHz/24bit も HR 扱いになる境界。
        track(8, "ひらがなけやき", "けやき坂46", "keyaki-mashiro", "真っ白なものは汚したくなる", "欅坂46", "欅坂46", 1, 48_000, 24),
        // 単一アーティストで複数アルバムのシリーズ。実測では 45 中 38 がこの形で、
        // シリーズ詳細のチップ行を出さない側の代表例（docs/adr/0011）。
        track(9, "夏色", "ゆず", "yuzu-going", "ゆずのね", "ゆず", "ゆず", 1, 44_100, 16),
        track(10, "栄光の架橋", "ゆず", "yuzu-going", "ゆずのね", "ゆず", "ゆず", 2, 44_100, 16),
        track(11, "友～旅立ちの時～", "ゆず", "yuzu-2-nen", "2-NI-", "ゆず", "ゆず", 1, 44_100, 16),
    )
}
