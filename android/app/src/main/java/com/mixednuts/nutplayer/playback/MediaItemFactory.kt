package com.mixednuts.nutplayer.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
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
) {
    suspend fun create(track: Track): MediaItem {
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

        return MediaItem.Builder()
            // MediaController 側で Track を引き当てるためのキー。
            .setMediaId(track.id.value.toString())
            .setUri(urlBuilder.stream(track.id))
            .setMediaMetadata(metadata)
            .build()
    }

    suspend fun create(tracks: List<Track>): List<MediaItem> = tracks.map { create(it) }
}
