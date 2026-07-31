package com.mixednuts.nutplayer.data.remote.interceptor

import com.mixednuts.nutplayer.data.preference.SessionStore
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

/**
 * 全リクエストに Bearer を付ける。
 *
 * ストリーミングも同じ経路を通す。PlayerDataSourceFactory が認証付きの
 * OkHttpClient をそのまま ExoPlayer へ渡すため、ヘッダの設定箇所は
 * ここ1つに保たれる（docs/03-detailed-design.md §5.4）。
 * DataSource 側へトークンを焼き込むと、更新後も古い値を送り続けてしまう。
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
