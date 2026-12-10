package com.mixednuts.nutplayer.playback

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.mixednuts.nutplayer.di.Authenticated
import dagger.hilt.android.qualifiers.ApplicationContext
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
 *
 * ## **スキームで開き方を分ける**（docs/adr/0076 決定6）
 *
 * オフラインの曲は `content://`（SAF）。
 * **以前は `OkHttpDataSource.Factory` を直に渡していたため、
 * スキームに関わらず HTTP として開こうとして `Malformed URL` で落ちていた。**
 *
 * ```
 * HttpDataSource$HttpDataSourceException: Malformed URL
 *     at OkHttpDataSource.makeRequest
 * ```
 *
 * [DefaultDataSource] がスキームを見て振り分ける。
 *
 * | URI | 開く相手 |
 * |---|---|
 * | `content://` | `ContentDataSource`（`ContentResolver` 越し） |
 * | `file://` | `FileDataSource` |
 * | `http(s)://` | **ここで渡した土台** = キャッシュ付きの OkHttp |
 *
 * ### 手元のファイルを **[CacheDataSource] で包まない**
 *
 * 包むのは HTTP の側だけにしてある。**手元にあるものを
 * ExoPlayer のキャッシュへ複製する意味が無い。**
 * 題材のアルバムは 1.6 GB あり、包むとそれが丸ごと二重に置かれる。
 *
 * 入れ子の順が効いている。`DefaultDataSource(Cache(OkHttp))` なので、
 * **キャッシュは HTTP の下にしか居ない。**
 */
@UnstableApi
@Singleton
class PlayerDataSourceFactory @Inject constructor(
    @ApplicationContext private val context: Context,
    @Authenticated private val okHttpClient: OkHttpClient,
    private val cache: SimpleCache,
) {
    fun create(): DataSource.Factory {
        val cachedHttp = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(OkHttpDataSource.Factory(okHttpClient))
            // キャッシュ書き込みに失敗しても再生は続ける。
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        /*
         * **土台として渡す。** `DefaultDataSource` は `content://` `file://`
         * `asset://` などを自分で開き、**それ以外を土台へ回す。**
         * つまり HTTP だけがキャッシュを通る。
         */
        return DefaultDataSource.Factory(context, cachedHttp)
    }
}
