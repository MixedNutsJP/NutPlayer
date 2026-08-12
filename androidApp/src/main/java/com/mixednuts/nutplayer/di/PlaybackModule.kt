package com.mixednuts.nutplayer.di

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.mixednuts.nutplayer.data.preference.SettingsDataStore
import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.domain.playback.StreamUrlResolver
import com.mixednuts.nutplayer.domain.time.Clock
import com.mixednuts.nutplayer.playback.PlaybackConnection
import com.mixednuts.nutplayer.playback.StreamUrlBuilder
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
import kotlin.random.Random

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

    /** プロセス全体で生きるスコープ。再生操作の投げ込み先。 */
    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob())

    /**
     * シャッフル再生の開始位置に使う。
     *
     * `Random.Default` を直接使わず注入するのは、テストで種を固定して
     * `QueueStarter` の開始位置を検証できるようにするため（[Clock] と同じ考え方）。
     */
    @Provides
    fun provideRandom(): Random = Random.Default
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

    /**
     * domain 側は接続先の設定を知らないため、URL の解決はインターフェース越しに行う
     * （docs/adr/0033）。実装は接続先を DataStore から読む Android 側のクラス。
     */
    @Binds
    @Singleton
    abstract fun bindStreamUrlResolver(impl: StreamUrlBuilder): StreamUrlResolver
}
