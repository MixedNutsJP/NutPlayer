package com.mixednuts.nutplayer.di

import com.mixednuts.nutplayer.BuildConfig
import com.mixednuts.nutplayer.data.preference.SettingsDataStore
import com.mixednuts.nutplayer.domain.network.ServerUrlProvider
import com.mixednuts.nutplayer.remote.api.NutPlayerApi
import com.mixednuts.nutplayer.remote.authenticator.TokenAuthenticator
import com.mixednuts.nutplayer.remote.interceptor.AuthInterceptor
import com.mixednuts.nutplayer.remote.interceptor.ServerUrlInterceptor
import com.mixednuts.nutplayer.update.GitHubReleaseApi
import com.mixednuts.nutplayer.update.UpdateSource
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    /**
     * Retrofit は生成時にベース URL を要求するが、接続先は実行時にしか決まらない。
     * ここは常にこの仮値を入れ、実際の宛先は [ServerUrlInterceptor] が
     * リクエスト毎に差し替える（設定変更が再起動なしで効く）。
     */
    private const val PLACEHOLDER_BASE_URL = "http://localhost/"

    /**
     * 接続の確立に待つ時間。**読み出しとは別に、短く取る。**
     *
     * OkHttp 4.x はアドレスを**順に**試す（並列の Happy Eyeballs は無い）ので、
     * DNS の答えに到達できないアドレスが1つ混ざると、その1つでこの秒数を丸ごと待つ。
     *
     * 2026-08-12 に実測した。古い A レコードを掴んだ状態で 30 秒設定だと、
     * **1リクエストあたり約21秒**を捨てていた（IPv6 を先に試せば同じ要求が 885ms）。
     *
     * 10 秒はモバイル回線でも確立に足りる。**根本は DNS 側**だが、
     * 到達できないアドレスは今後も混ざりうるので、待ちの上限は握っておく。
     */
    private const val CONNECT_TIMEOUT_SECONDS = 10L

    /**
     * 応答を待つ時間。**確立とは事情が違う**ので分ける。
     * 同期は 1,000 件を1度に返すため、短くすると正常な要求を切ってしまう。
     */
    private const val READ_TIMEOUT_SECONDS = 30L

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    /**
     * **アプリの更新だけに使う、素のクライアント**（docs/adr/0075 決定6）。
     *
     * インターセプタを1つも載せない。
     *
     * | 載せると | 起きること |
     * |---|---|
     * | `AuthInterceptor` | **NutStream のトークンが GitHub へ飛ぶ** |
     * | `ServerUrlInterceptor` | GitHub 宛が利用者のサーバへ書き換わる |
     *
     * **リダイレクトの追従は既定のまま残す。** 資産の URL は
     * `objects.githubusercontent.com` へ 302 する。
     */
    @Provides
    @Singleton
    @ForUpdate
    fun provideUpdateClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    /** GitHub Releases の読み取り（docs/adr/0075 決定5）。**宛先は固定。** */
    @Provides
    @Singleton
    fun provideGitHubReleaseApi(
        @ForUpdate client: OkHttpClient,
        json: Json,
    ): GitHubReleaseApi = Retrofit.Builder()
        .baseUrl(UpdateSource.API_BASE_URL)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(GitHubReleaseApi::class.java)

    /**
     * 認証系のログはボディを出さない。パスワードとトークンが記録されるため
     * （docs/05-data-model.md §4）。
     */
    @Provides
    @Singleton
    fun provideLoggingInterceptor(): HttpLoggingInterceptor =
        HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }

    @Provides
    @Singleton
    @NoAuth
    fun provideNoAuthClient(
        logging: HttpLoggingInterceptor,
        serverUrlInterceptor: ServerUrlInterceptor,
    ): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .addInterceptor(serverUrlInterceptor)
            .addInterceptor(logging)
            .build()

    @Provides
    @Singleton
    @Authenticated
    fun provideAuthenticatedClient(
        logging: HttpLoggingInterceptor,
        serverUrlInterceptor: ServerUrlInterceptor,
        authInterceptor: AuthInterceptor,
        tokenAuthenticator: TokenAuthenticator,
    ): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            // 宛先を確定させてから Bearer を載せる順にする。
            .addInterceptor(serverUrlInterceptor)
            .addInterceptor(authInterceptor)
            .addInterceptor(logging)
            .authenticator(tokenAuthenticator)
            .build()

    @Provides
    @Singleton
    @Authenticated
    fun provideAuthenticatedRetrofit(
        @Authenticated client: OkHttpClient,
        json: Json,
    ): Retrofit = buildRetrofit(client, json)

    @Provides
    @Singleton
    @NoAuth
    fun provideNoAuthRetrofit(
        @NoAuth client: OkHttpClient,
        json: Json,
    ): Retrofit = buildRetrofit(client, json)

    @Provides
    @Singleton
    fun provideNutPlayerApi(@Authenticated retrofit: Retrofit): NutPlayerApi =
        retrofit.create(NutPlayerApi::class.java)

    private fun buildRetrofit(client: OkHttpClient, json: Json): Retrofit =
        Retrofit.Builder()
            .baseUrl(PLACEHOLDER_BASE_URL)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class NetworkBindsModule {

    /**
     * 通信層は `shared` にあり、接続先の保存先（DataStore）を知らない
     * （→ docs/adr/0038）。実装をここで結び付ける。
     */
    @Binds
    @Singleton
    abstract fun bindServerUrlProvider(impl: SettingsDataStore): ServerUrlProvider
}
