package com.mixednuts.nutplayer.deeplink

import com.mixednuts.nutplayer.domain.auth.HandoffCode
import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * `nutplayer://login?code=...&server=...` の中身を取り出す（docs/adr/0021、0028）。
 *
 * `android.net.Uri` を使わないのは **src/test で Stub! を投げる**ため。
 * [java.net.URI] なら解析を純粋関数のまま JVM テストで固定できる。
 * `RouteArgumentCodec` が `java.util.Base64` を選んだのと同じ判断（docs/adr/0010）。
 *
 * **外から来る値なので例外を投げない。** スキーム違い・ホスト違い・コード無し・
 * 壊れた URI は全て `null` を返し、呼び出し側は「何もしない」で終える。
 */
object HandoffLinkParser {

    const val SCHEME: String = "nutplayer"
    const val HOST: String = "login"
    const val QUERY_CODE: String = "code"
    const val QUERY_SERVER: String = "server"

    /**
     * **`server` が無くても、壊れていても、コードさえ読めれば成立させる。**
     * 古い招待リンクには `server` が入っておらず、そこを弾くと従来の経路が死ぬ。
     * 接続先が使えないときは、これまでどおり利用者が手で設定する経路に落ちる。
     */
    fun parse(uri: String?): HandoffLink? {
        val parsed = parseOrNull(uri) ?: return null
        if (!parsed.scheme.equals(SCHEME, ignoreCase = true)) return null
        if (!parsed.host.equals(HOST, ignoreCase = true)) return null

        val code = queryValue(parsed.rawQuery, QUERY_CODE) ?: return null
        if (code.isBlank()) return null

        return HandoffLink(
            code = HandoffCode(code),
            server = HandoffServerUrl.of(queryValue(parsed.rawQuery, QUERY_SERVER)),
        )
    }

    private fun parseOrNull(uri: String?): URI? {
        if (uri.isNullOrBlank()) return null
        return try {
            URI(uri)
        } catch (_: URISyntaxException) {
            null
        }
    }

    /**
     * **生のクエリを先に分割してから復号する。**
     * [URI.getQuery] はクエリ全体を復号して返すため、それを `&` や `=` で割ると、
     * 値の中に符号化された区切り文字が含まれていたときに切り違える。
     */
    private fun queryValue(rawQuery: String?, key: String): String? {
        if (rawQuery.isNullOrEmpty()) return null
        return rawQuery.split('&')
            .firstOrNull { it.substringBefore('=') == key }
            ?.let { decodeOrNull(it.substringAfter('=', missingDelimiterValue = "")) }
    }

    private fun decodeOrNull(encoded: String): String? = try {
        URLDecoder.decode(encoded, StandardCharsets.UTF_8.name())
    } catch (_: IllegalArgumentException) {
        // 壊れたパーセント符号（`%zz` など）。リンクごと無効として扱う。
        null
    }
}
