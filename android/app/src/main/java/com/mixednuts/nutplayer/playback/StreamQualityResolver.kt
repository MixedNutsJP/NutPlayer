package com.mixednuts.nutplayer.playback

import com.mixednuts.nutplayer.data.preference.SettingsDataStore
import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.network.NetworkStateProvider
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * いま使う音質を決める（docs/adr/0025）。
 *
 * 設定（接続種別ごとの2値）と、現在の回線が従量かどうかを突き合わせるだけ。
 * 規則そのものは `StreamQualityPreference.resolve` にあり、そちらは純粋関数なので
 * 端末なしで検証できる。
 */
@Singleton
class StreamQualityResolver @Inject constructor(
    private val settings: SettingsDataStore,
    private val network: NetworkStateProvider,
) {
    suspend fun resolve(): StreamQuality =
        settings.observe().first().streamQuality.resolve(network.isMetered())
}
