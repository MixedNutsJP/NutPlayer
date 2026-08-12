package com.mixednuts.nutplayer.deeplink

import java.net.URI
import java.net.URISyntaxException

/**
 * 招待リンクが名乗った接続先（docs/adr/0028）。
 *
 * **[of] を通したものしか作れない。** 外から来た文字列をそのまま接続先にすると、
 * 細工したリンクで利用者を別のサーバへ向けられる。検査を型で強制する。
 */
class HandoffServerUrl private constructor(
    /** 設定へ保存する形。末尾のスラッシュは落としてある。 */
    val value: String,
    /** 利用者に見せるホスト名。確認ダイアログはこれを出す。 */
    val host: String,
) {
    override fun toString(): String = value

    override fun equals(other: Any?): Boolean =
        other is HandoffServerUrl && other.value == value

    override fun hashCode(): Int = value.hashCode()

    companion object {

        private const val SCHEME_HTTPS = "https"

        /**
         * 検査して受け入れられる形に整える。**受け入れられないものは `null`。**
         *
         * 弾くもの:
         *
         * | | なぜ |
         * |---|---|
         * | http | 盗聴・改竄されうる経路へ誘導される |
         * | 資格情報つき（`https://a@evil`） | **表示は `a` に見えて実際の宛先は `evil`**。狙って混同させられる |
         * | ホストなし | 宛先が定まらない |
         * | クエリ・フラグメント | 接続先として意味を持たない。付いていること自体が細工の兆候 |
         *
         * パスは残す。`https://host/nutstream` のような配置を
         * `ServerUrlRewriter` が接頭辞として扱えるため。
         */
        fun of(raw: String?): HandoffServerUrl? {
            if (raw.isNullOrBlank()) return null

            val uri = try {
                URI(raw.trim())
            } catch (_: URISyntaxException) {
                return null
            }

            if (!SCHEME_HTTPS.equals(uri.scheme, ignoreCase = true)) return null
            if (uri.userInfo != null) return null
            if (uri.query != null || uri.fragment != null) return null

            val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
            val port = if (uri.port >= 0) ":${uri.port}" else ""
            val path = uri.path.orEmpty().trimEnd('/')

            return HandoffServerUrl(
                value = "$SCHEME_HTTPS://$host$port$path",
                host = host,
            )
        }
    }
}
