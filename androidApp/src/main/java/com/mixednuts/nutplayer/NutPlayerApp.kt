package com.mixednuts.nutplayer

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.mixednuts.nutplayer.playback.effect.EffectSettingsApplier
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import javax.inject.Provider

/**
 * Coil の `AsyncImage` は既定の [ImageLoader] を暗黙に使う。
 * ここで差し替えることで、呼び出し側にローダを配らずに認証を効かせる
 * （docs/03-detailed-design.md §7）。
 *
 * [Provider] で受けるのは、Hilt の注入が済む前に Coil から呼ばれるのを避けるため。
 */
@HiltAndroidApp
class NutPlayerApp : Application(), ImageLoaderFactory {

    // Hilt のフィールド注入は lateinit var が不可避。docs/06 §1.2 の明示的な例外。
    @Inject lateinit var imageLoader: Provider<ImageLoader>

    /**
     * 保存済みのエフェクト設定を再生側へ流し込む。
     *
     * PlaybackService ではなくここから起動するのは、**サービスが動いていない間の
     * 設定変更を取り逃さない**ため（docs/07-audio-dsp.md §9）。
     */
    @Inject lateinit var effectSettingsApplier: EffectSettingsApplier

    override fun onCreate() {
        super.onCreate()
        effectSettingsApplier.start()
    }

    override fun newImageLoader(): ImageLoader = imageLoader.get()
}
