package com.mixednuts.nutplayer.playback

import com.mixednuts.nutplayer.data.preference.SettingsDataStore
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.CoverSize
import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.model.TrackId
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
) {
    /**
     * 音質に既定値を持たせない。呼び出し側が毎回選ぶ。
     *
     * 既定値を置くと、書き出しのように「常に原音であるべき」経路と
     * 再生のように「回線で変わる」経路が、見た目では区別できなくなる。
     */
    suspend fun stream(trackId: TrackId, quality: StreamQuality): String =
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
        const val COVER_PATH = "/api/v1/cover"
        const val STREAM_PATH = "/api/v1/stream"

        /**
         * 組み立ての規則だけを取り出したもの。設定を読まないので試験はここを直接叩く。
         *
         * **[StreamQuality.ORIGIN] のときはクエリを付けない**（docs/adr/0025 決定3）。
         * サーバ契約では省略時が origin なので結果は同じだが、
         * `CacheDataSource` の鍵が URL 文字列そのものなので、
         * 付けると**既存の音声キャッシュが一斉に迷子になる**。
         */
        fun streamUrl(base: String, trackId: TrackId, quality: StreamQuality): String {
            val url = "$base$STREAM_PATH/${trackId.value}"
            return if (quality == StreamQuality.ORIGIN) {
                url
            } else {
                "$url?quality=${quality.parameter}"
            }
        }
    }
}
