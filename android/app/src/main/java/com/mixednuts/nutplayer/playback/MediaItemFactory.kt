package com.mixednuts.nutplayer.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.model.Track
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Track を MediaItem へ変換する。
 *
 * MediaMetadata を埋めておくと、通知・ロック画面・Bluetooth 機器・Android Auto の
 * 表示がすべて揃う。ここを省くとファイル名が出るだけになる。
 */
@Singleton
class MediaItemFactory @Inject constructor(
    private val urlBuilder: StreamUrlBuilder,
    private val qualityResolver: StreamQualityResolver,
) {
    suspend fun create(track: Track): MediaItem = create(track, qualityResolver.resolve())

    /**
     * **キュー全体で音質を1回だけ解決する**（docs/adr/0025 決定5）。
     *
     * 曲ごとに解決すると、投入中に回線が切り替わったときに
     * 「先頭は原音・末尾は mp3」という一貫しないキューができる。
     * 1,943曲ぶん DataStore を読み直さずに済むという実利もある。
     */
    suspend fun create(tracks: List<Track>): List<MediaItem> {
        val quality = qualityResolver.resolve()
        return tracks.map { create(it, quality) }
    }

    private suspend fun create(track: Track, quality: StreamQuality): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            // 曲ごとの実演者を表示する。集約キーの albumArtist とは別。
            .setArtist(track.artist.ifBlank { track.albumArtist.value })
            .setAlbumTitle(track.albumTitle)
            .setAlbumArtist(track.albumArtist.value)
            .setTrackNumber(track.trackNumber)
            .setDiscNumber(track.discNumber)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .apply {
                if (track.hasArtwork) {
                    setArtworkUri(android.net.Uri.parse(urlBuilder.cover(track.albumId)))
                }
            }
            .build()

        // setMimeType は**呼ばない**（docs/adr/0025 決定4）。variant 未生成の曲や
        // 原本が mp3 の曲では、middle を要求してもサーバが原音へフォールバックする。
        // quality からコーデックを決め打ちすると、そこで壊れる。
        // URL に拡張子が無いので、もともと Content-Type と中身での判別に任せている。
        return MediaItem.Builder()
            // MediaController 側で Track を引き当てるためのキー。
            .setMediaId(track.id.value.toString())
            .setUri(urlBuilder.stream(track.id, quality))
            .setMediaMetadata(metadata)
            .build()
    }
}
