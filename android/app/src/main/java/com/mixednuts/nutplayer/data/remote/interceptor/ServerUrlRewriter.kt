package com.mixednuts.nutplayer.data.remote.interceptor

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import javax.inject.Inject

/**
 * リクエストの宛先をサーバ設定値へ移す。副作用を持たないため単体で試験できる。
 *
 * 設定の読み出しは [ServerUrlInterceptor] の責務とし、ここでは文字列を受けるだけにする。
 */
class ServerUrlRewriter @Inject constructor() {

    /**
     * [request] の宛先を [baseUrl] のスキーム・ホスト・ポート（およびパス接頭辞）へ移す。
     *
     * [baseUrl] が空、または URL として解釈できない場合は書き換えずに返す。
     * 設定前は接続に失敗するが、UI 側が先にサーバ設定画面へ誘導する。
     */
    fun rewrite(request: Request, baseUrl: String): Request {
        val base: HttpUrl = baseUrl.toHttpUrlOrNull() ?: return request
        val prefix = base.encodedPath.trimEnd('/')
        val destination = request.url.newBuilder()
            .scheme(base.scheme)
            .host(base.host)
            .port(base.port)
            .encodedPath(prefix + request.url.encodedPath)
            .build()
        return request.newBuilder().url(destination).build()
    }
}
