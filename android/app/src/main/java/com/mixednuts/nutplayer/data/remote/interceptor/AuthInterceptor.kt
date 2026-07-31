package com.mixednuts.nutplayer.data.remote.interceptor

import com.mixednuts.nutplayer.data.preference.SessionStore
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

/**
 * 全リクエストに Bearer を付ける。
 *
 * ExoPlayer はこのインターセプタを通らないため、ストリーミング用の DataSource には
 * 別途ヘッダを設定する必要がある（docs/03-detailed-design.md §5.4）。
 */
class AuthInterceptor @Inject constructor(
    private val sessionStore: SessionStore,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val token = sessionStore.readAccessToken()
        val request = if (token.isNullOrBlank()) {
            chain.request()
        } else {
            chain.request().newBuilder()
                .header("Authorization", "Bearer $token")
                .build()
        }
        return chain.proceed(request)
    }
}
