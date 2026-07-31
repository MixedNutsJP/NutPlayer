package com.mixednuts.nutplayer.data.remote.interceptor

import com.mixednuts.nutplayer.data.preference.SettingsDataStore
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * リクエスト送信時に接続先を設定値へ差し替える。
 *
 * Retrofit は生成時にベース URL を確定させるため、シングルトンのままでは
 * 「サーバを変更」しても再起動するまで旧 URL を使い続けてしまう。
 * ベース URL は NetworkModule 側で固定の仮値に置き、
 * 実際の宛先は毎リクエストここで解決する。
 *
 * ExoPlayer 経由のストリーミングは StreamUrlBuilder が既に絶対 URL を組むため
 * 書き換え結果は同じになる。二重に効いても害はない。
 *
 * OkHttp のインターセプタはワーカースレッドから同期的に呼ばれるので
 * [runBlocking] で受けてよい。DataStore は初回以降メモリ上の値を返すため実質待たない。
 */
@Singleton
class ServerUrlInterceptor @Inject constructor(
    private val settings: SettingsDataStore,
    private val rewriter: ServerUrlRewriter,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val configured = runBlocking { settings.readServerBaseUrl() }
        return chain.proceed(rewriter.rewrite(chain.request(), configured))
    }
}
