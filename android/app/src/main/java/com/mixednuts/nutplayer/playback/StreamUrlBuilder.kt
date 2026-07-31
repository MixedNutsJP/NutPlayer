package com.mixednuts.nutplayer.playback

import com.mixednuts.nutplayer.data.preference.SettingsDataStore
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.TrackId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 再生とジャケットの URL を組み立てる。
 *
 * トークンはクエリ文字列に載せない（nginx のアクセスログに残るため）。
 * 認証は Authorization ヘッダで通す。
 */
@Singleton
class StreamUrlBuilder @Inject constructor(
    private val settings: SettingsDataStore,
) {
    suspend fun stream(trackId: TrackId): String =
        "${base()}/api/v1/stream/${trackId.value}"

    suspend fun cover(albumId: AlbumId, size: Int = DEFAULT_COVER_SIZE): String =
        "${coverBase()}/${albumId.value}?size=$size"

    /**
     * ジャケット URL の前半。
     *
     * UI は Composable から suspend を呼べないため、あらかじめ解決しておいて
     * 同期的に組み立てられるようにする。
     */
    suspend fun coverBase(): String = "${base()}/api/v1/cover"

    private suspend fun base(): String = settings.readServerBaseUrl().trimEnd('/')

    private companion object {
        const val DEFAULT_COVER_SIZE = 512
    }
}
