package com.mixednuts.nutplayer.playback

import com.mixednuts.nutplayer.data.preference.SettingsDataStore
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.CoverSize
import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.playback.StreamUrlResolver
import com.mixednuts.nutplayer.remote.StreamUrls
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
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
) : StreamUrlResolver {

    override suspend fun stream(trackId: TrackId, quality: StreamQuality): String =
        streamUrl(base(), trackId, quality)

    suspend fun cover(albumId: AlbumId, size: CoverSize = CoverSize.FULL): String =
        "${base()}$COVER_PATH/${albumId.value}?size=${size.parameter}"

    /**
     * ジャケット URL の前半。
     *
     * UI は Composable から suspend を呼べないため、あらかじめ解決しておいて
     * 同期的に組み立てられるようにする。
     *
     * Flow で返すのは、サーバ変更を再起動なしで反映させるため。
     * 一度きりの読み出しだと、変更後も古いホストへ画像を取りに行ってしまう。
     */
    fun observeCoverBase(): Flow<String> =
        settings.observe().map { "${it.serverBaseUrl.trimEnd('/')}$COVER_PATH" }

    private suspend fun base(): String = settings.readServerBaseUrl().trimEnd('/')

    internal companion object {
        /**
         * 組み立ての規則は `shared` の [StreamUrls] に置いた（docs/adr/0042）。
         * Windows 版も同じ契約で話すので、パスとクエリの決め方を写さない。
         *
         * ここに残しているのは**互換のための別名**だけ。試験もそちらを直接叩く。
         */
        const val COVER_PATH = StreamUrls.COVER_PATH
        const val STREAM_PATH = StreamUrls.STREAM_PATH

        fun streamUrl(base: String, trackId: TrackId, quality: StreamQuality): String =
            StreamUrls.stream(base, trackId, quality)
    }
}
