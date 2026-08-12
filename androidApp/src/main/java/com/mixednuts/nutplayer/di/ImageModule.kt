package com.mixednuts.nutplayer.di

import android.content.Context
import coil.ImageLoader
import coil.disk.DiskCache
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Singleton

/**
 * ジャケット取得用の [ImageLoader]。
 *
 * Coil は既定で**自前の OkHttpClient を作る**ため、そのままでは
 * `AuthInterceptor` も `ServerUrlInterceptor` も通らず、`/api/v1/cover` が
 * 401 になって画像が出ない。認証付きクライアントを明示的に渡す。
 */
@Module
@InstallIn(SingletonComponent::class)
object ImageModule {

    private const val DISK_CACHE_BYTES = 256L * 1024 * 1024

    @Provides
    @Singleton
    fun provideImageLoader(
        @ApplicationContext context: Context,
        @Authenticated client: OkHttpClient,
    ): ImageLoader = ImageLoader.Builder(context)
        .okHttpClient(client)
        // album_id が内容依存で、サーバも immutable を返すためディスクに残して良い。
        .diskCache {
            DiskCache.Builder()
                .directory(context.cacheDir.resolve("cover"))
                .maxSizeBytes(DISK_CACHE_BYTES)
                .build()
        }
        .crossfade(true)
        .build()
}
