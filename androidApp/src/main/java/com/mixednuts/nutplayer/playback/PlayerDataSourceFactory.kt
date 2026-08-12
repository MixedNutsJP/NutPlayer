package com.mixednuts.nutplayer.playback

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.mixednuts.nutplayer.di.Authenticated
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 再生用のデータソース。
 *
 * data 層と**同じ認証付き OkHttpClient** を渡すことで、AuthInterceptor と
 * TokenAuthenticator がそのまま効く。`setDefaultRequestProperties` で固定ヘッダを
 * 焼き込む方法は採らない。トークンはリフレッシュで更新されるため、生成時に固定すると
 * 更新後に 401 が続いてしまう。
 *
 * CacheDataSource で包むことで、一度読んだ範囲は再取得しない。モバイル回線の
 * 通信量は「初回のみ」になる。
 */
@UnstableApi
@Singleton
class PlayerDataSourceFactory @Inject constructor(
    @Authenticated private val okHttpClient: OkHttpClient,
    private val cache: SimpleCache,
) {
    fun create(): DataSource.Factory {
        val upstream = OkHttpDataSource.Factory(okHttpClient)
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
            // キャッシュ書き込みに失敗しても再生は続ける。
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }
}
