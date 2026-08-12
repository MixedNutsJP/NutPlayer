package com.mixednuts.nutplayer.remote

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.CoverSize
import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.model.TrackId

/**
 * 音声とジャケットの URL の組み立て規則（docs/04-api-design.md）。
 *
 * **接続先を知らない。** ベース URL は呼び出し側が渡す。
 * 接続先の保存はプラットフォームごとに違う（→ [ADR-0038](../../../../../../../docs/adr/0038-share-the-network-layer.md) 決定2）が、
 * **パスと問い合わせの組み立ては契約そのもの**なので共有する。
 *
 * トークンはクエリ文字列に載せない（nginx のアクセスログに残るため）。
 * 認証は Authorization ヘッダで通す。
 */
object StreamUrls {

    const val COVER_PATH = "/api/v1/cover"
    const val STREAM_PATH = "/api/v1/stream"

    /**
     * 音声の URL。
     *
     * **[StreamQuality.ORIGIN] のときはクエリを付けない**（docs/adr/0025 決定3）。
     * サーバ契約では省略時が origin なので結果は同じだが、
     * Media3 の `CacheDataSource` は鍵が URL 文字列そのものなので、
     * 付けると**既存の音声キャッシュが一斉に迷子になる**。
     */
    fun stream(base: String, trackId: TrackId, quality: StreamQuality): String {
        val url = "${base.trimEnd('/')}$STREAM_PATH/${trackId.value}"
        return if (quality == StreamQuality.ORIGIN) {
            url
        } else {
            "$url?quality=${quality.parameter}"
        }
    }

    fun cover(base: String, albumId: AlbumId, size: CoverSize): String =
        "${base.trimEnd('/')}$COVER_PATH/${albumId.value}?size=${size.parameter}"
}
