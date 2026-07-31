package com.mixednuts.nutplayer.di

import com.mixednuts.nutplayer.BuildConfig
import com.mixednuts.nutplayer.data.preference.SettingsDataStore
import com.mixednuts.nutplayer.data.remote.api.NutPlayerApi
import com.mixednuts.nutplayer.data.remote.authenticator.TokenAuthenticator
import com.mixednuts.nutplayer.data.remote.interceptor.AuthInterceptor
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking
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

    /** サーバ URL 未設定でも Retrofit を生成できるようにするための仮ベース。 */
    private const val PLACEHOLDER_BASE_URL = "http://localhost/"

    private const val TIMEOUT_SECONDS = 30L

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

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
    fun provideNoAuthClient(logging: HttpLoggingInterceptor): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .addInterceptor(logging)
            .build()

    @Provides
    @Singleton
    @Authenticated
    fun provideAuthenticatedClient(
        logging: HttpLoggingInterceptor,
        authInterceptor: AuthInterceptor,
        tokenAuthenticator: TokenAuthenticator,
    ): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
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
        settings: SettingsDataStore,
    ): Retrofit = buildRetrofit(client, json, settings)

    @Provides
    @Singleton
    @NoAuth
    fun provideNoAuthRetrofit(
        @NoAuth client: OkHttpClient,
        json: Json,
        settings: SettingsDataStore,
    ): Retrofit = buildRetrofit(client, json, settings)

    @Provides
    @Singleton
    fun provideNutPlayerApi(@Authenticated retrofit: Retrofit): NutPlayerApi =
        retrofit.create(NutPlayerApi::class.java)

    private fun buildRetrofit(
        client: OkHttpClient,
        json: Json,
        settings: SettingsDataStore,
    ): Retrofit {
        // Retrofit は生成時にベース URL を要求する。設定前は仮値を入れ、
        // 実際の接続先は保存済みの値で組み立て直す（M4 で動的化する）。
        val configured = runBlocking { settings.readServerBaseUrl() }
        val baseUrl = if (configured.isBlank()) PLACEHOLDER_BASE_URL else "$configured/"
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
    }
}
