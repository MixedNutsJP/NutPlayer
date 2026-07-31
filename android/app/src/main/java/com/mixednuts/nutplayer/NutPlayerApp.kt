package com.mixednuts.nutplayer

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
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

    override fun newImageLoader(): ImageLoader = imageLoader.get()
}
