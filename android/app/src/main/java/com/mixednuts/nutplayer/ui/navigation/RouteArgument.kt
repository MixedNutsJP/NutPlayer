package com.mixednuts.nutplayer.ui.navigation

import java.util.Base64

/**
 * route に載せる可変引数の符号化。**生値を埋めてよい引数は作らない**（docs/adr/0010）。
 *
 * 実ライブラリには `μ's`（アポストロフィ）や `V.A. / Various`（スラッシュ）が含まれる。
 * スラッシュは route のセグメントを割るため、生のままでは画面が開かない。
 *
 * `android.net.Uri.encode` ではなく [Base64] を使う理由:
 *
 * 1. Base64url の文字集合は `A-Z a-z 0-9 - _` だけで `%` `+` `/` を含まない。
 *    Navigation が取り出し時に Uri のデコードを掛けても値が変わらない
 * 2. `android.net.Uri` は src/test で Stub! を投げる。java.util.Base64 は minSdk 26 で
 *    そのまま使えるため、**符号化の往復をユニットテストで固定できる**
 */
object RouteArgumentCodec {

    private val encoder: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder: Base64.Decoder = Base64.getUrlDecoder()

    fun encode(value: String): String =
        encoder.encodeToString(value.toByteArray(Charsets.UTF_8))

    fun decode(encoded: String): String =
        String(decoder.decode(encoded), Charsets.UTF_8)
}
