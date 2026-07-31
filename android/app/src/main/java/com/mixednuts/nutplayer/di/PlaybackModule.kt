package com.mixednuts.nutplayer.di

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.RenderersFactory
import com.mixednuts.nutplayer.data.preference.SettingsDataStore
import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.playback.PlaybackConnection
import com.mixednuts.nutplayer.playback.effect.AudioEffectController
import com.mixednuts.nutplayer.playback.effect.NoOpAudioEffectController
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object PlaybackModule {

    private const val CACHE_DIR_NAME = "media"

    /**
     * 再生済みデータを再取得しないためのキャッシュ。
     *
     * 同一ディレクトリに複数インスタンスを作ると実行時例外になるため、
     * 必ず @Singleton で1つだけ生成する。
     */
    @Provides
    @Singleton
    @UnstableApi
    fun provideSimpleCache(
        @ApplicationContext context: Context,
        settings: SettingsDataStore,
    ): SimpleCache {
        // 上限は設定値。変更の反映にはアプリ再起動が必要。
        val limitBytes = runBlocking { settings.observe().first().audioCacheLimitBytes }
        return SimpleCache(
            File(context.cacheDir, CACHE_DIR_NAME),
            LeastRecentlyUsedCacheEvictor(limitBytes),
            StandaloneDatabaseProvider(context),
        )
    }

    /**
     * 将来 AudioProcessor チェーンを挟むための差し込み口（docs/adr/0009）。
     *
     * ここを DI 経由にしておかないと、EQ を入れる際に PlaybackService の
     * 組み立てを書き換える必要が生じる。
     */
    @Provides
    @Singleton
    @UnstableApi
    fun provideRenderersFactory(
        @ApplicationContext context: Context,
    ): RenderersFactory = DefaultRenderersFactory(context)

    /** プロセス全体で生きるスコープ。再生操作の投げ込み先。 */
    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob())
}

@Module
@InstallIn(SingletonComponent::class)
abstract class PlaybackBindsModule {

    // PlaybackConnection が @UnstableApi のため、この束ねにも必要。
    // ファイル全体ではなく該当箇所に限定して付ける（docs/06 §5）。
    @Binds
    @Singleton
    @UnstableApi
    abstract fun bindPlaybackController(impl: PlaybackConnection): PlaybackController

    /** v1 は No-Op。実装を入れるときはこの1行を差し替えるだけでよい（docs/adr/0009）。 */
    @Binds
    @Singleton
    abstract fun bindAudioEffectController(
        impl: NoOpAudioEffectController,
    ): AudioEffectController
}
