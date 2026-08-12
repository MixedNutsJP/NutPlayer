package com.mixednuts.nutplayer.di

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.RenderersFactory
import com.mixednuts.nutplayer.playback.effect.EffectRenderersFactory
import com.mixednuts.nutplayer.playback.effect.NutEffectAudioProcessor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * EQ / FX の供給。
 *
 * `RenderersFactory` を `PlaybackModule` ではなくここに置くのは、v2 で
 * **エフェクト専用の関心事になった**ため。再生一般のモジュールに置くと
 * `PlaybackModule` が `playback/effect/` の中身を知ることになる
 * （docs/03-detailed-design.md §7）。
 *
 * `EffectSettingsBus` / `NutEffectAudioProcessor` / `EffectSettingsApplier` は
 * `@Inject constructor` + `@Singleton` で自明に解決されるため @Provides は不要。
 */
@Module
@InstallIn(SingletonComponent::class)
object AudioEffectModule {

    @Provides
    @Singleton
    @UnstableApi
    fun provideRenderersFactory(
        @ApplicationContext context: Context,
        effectProcessor: NutEffectAudioProcessor,
    ): RenderersFactory = EffectRenderersFactory(context, effectProcessor)
}
