package com.mixednuts.nutplayer.desktop.data

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.mixednuts.nutplayer.domain.auth.SessionStore
import com.mixednuts.nutplayer.domain.network.ServerUrlProvider
import com.mixednuts.nutplayer.remote.ErrorMapper
import com.mixednuts.nutplayer.remote.api.AuthApi
import com.mixednuts.nutplayer.remote.api.NutPlayerApi
import com.mixednuts.nutplayer.remote.authenticator.SessionLostNotifier
import com.mixednuts.nutplayer.remote.authenticator.TokenAuthenticator
import com.mixednuts.nutplayer.remote.interceptor.AuthInterceptor
import com.mixednuts.nutplayer.remote.interceptor.ServerUrlInterceptor
import com.mixednuts.nutplayer.remote.interceptor.ServerUrlRewriter
import com.mixednuts.nutplayer.update.GitHubReleaseApi
import com.mixednuts.nutplayer.update.UpdateSource
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit

/**
 * 通信の組み立て（docs/adr/0041）。
 *
 * Android の `di/NetworkModule` に相当する。**`shared` の `remote/` をそのまま使い**、
 * ここでは OkHttp と Retrofit を組むだけ。インターセプタも認証器も共有のものを差す。
 *
 * Hilt が居ないので手で繋ぐ（[ADR-0033](../../../../../../../docs/adr/0033-build-windows-with-kmp.md) 決定4）。
 */
class DesktopNetwork(
    serverUrls: ServerUrlProvider,
    sessionStore: SessionStore,
    onSessionLost: SessionLostNotifier,
    verbose: Boolean = false,
) {
    val json: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    val errorMapper: ErrorMapper = ErrorMapper(json)

    /**
     * 認証系のログはボディを出さない。**パスワードとトークンが記録される**ため
     * （docs/05-data-model.md §4）。Android 版と同じ扱い。
     */
    private val logging = HttpLoggingInterceptor().apply {
        level = if (verbose) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
    }

    private val serverUrlInterceptor = ServerUrlInterceptor(serverUrls, ServerUrlRewriter())

    /**
     * 認証を付けないクライアント。**ログインとリフレッシュはこちらを使う。**
     * 認証付きを使うとリフレッシュ自体が 401 を起こして無限再帰する（docs/adr/0008）。
     */
    private val noAuthClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .addInterceptor(serverUrlInterceptor)
        .addInterceptor(logging)
        .build()

    val authApi: AuthApi = buildRetrofit(noAuthClient).create(AuthApi::class.java)

    private val authenticatedClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        // 宛先を確定させてから Bearer を載せる順にする。
        .addInterceptor(serverUrlInterceptor)
        .addInterceptor(AuthInterceptor(sessionStore))
        .addInterceptor(logging)
        // AuthApi は循環するので Provider で遅らせる。ここでは既に組み上がっている。
        .authenticator(TokenAuthenticator(sessionStore, { authApi }, onSessionLost))
        .build()

    val api: NutPlayerApi = buildRetrofit(authenticatedClient).create(NutPlayerApi::class.java)

    /** 音声とジャケットの取得に使う。Retrofit を通さず直接叩く。 */
    val streamingClient: OkHttpClient = authenticatedClient

    /**
     * **アプリの更新だけに使う、素のクライアント**（docs/adr/0075 決定6）。
     *
     * 更新は GitHub Releases を見るので、上の2つは**どちらも使えない。**
     *
     * | 載っていると | 起きること |
     * |---|---|
     * | [AuthInterceptor] | **NutStream のトークンが GitHub へ飛ぶ** |
     * | [ServerUrlInterceptor] | GitHub 宛が利用者のサーバへ書き換わる |
     * | [TokenAuthenticator] | 401 でトークンを更新しに行く（筋合いが無い） |
     *
     * **リダイレクトの追従は既定のまま残す。** 資産の URL は
     * `objects.githubusercontent.com` へ 302 する。
     *
     * ログも載せない。**GitHub への通信は利用者のサーバと関係が無い。**
     */
    val updateClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    /** GitHub Releases の読み取り（docs/adr/0075 決定5）。**宛先は固定。** */
    val gitHubReleaseApi: GitHubReleaseApi = Retrofit.Builder()
        .baseUrl(UpdateSource.API_BASE_URL)
        .client(updateClient)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(GitHubReleaseApi::class.java)

    private fun buildRetrofit(client: OkHttpClient): Retrofit = Retrofit.Builder()
        // 実際の宛先は ServerUrlInterceptor が毎リクエスト差し替える。
        // Retrofit は生成時にベース URL を要求するので、ここは仮値。
        .baseUrl(PLACEHOLDER_BASE_URL)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    private companion object {
        const val PLACEHOLDER_BASE_URL = "http://localhost/"
        /**
         * 接続の確立に待つ時間。**読み出しとは別に、短く取る。**
         *
         * OkHttp 4.x はアドレスを**順に**試すので、DNS の答えに到達できない
         * アドレスが1つ混ざると、その1つでこの秒数を丸ごと待つ。
         * 2026-08-12 に 30 秒設定で**1リクエストあたり約21秒**を捨てているのを実測した
         * （androidApp/di/NetworkModule.kt に経緯）。
         */
        const val CONNECT_TIMEOUT_SECONDS = 10L

        /** 応答を待つ時間。同期は 1,000 件を1度に返すので短くしない。 */
        const val READ_TIMEOUT_SECONDS = 30L
    }
}
