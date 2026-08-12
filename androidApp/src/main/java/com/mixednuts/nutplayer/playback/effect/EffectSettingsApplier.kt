package com.mixednuts.nutplayer.playback.effect

import com.mixednuts.nutplayer.di.ApplicationScope
import com.mixednuts.nutplayer.domain.repository.AudioEffectRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 保存済みの設定を [EffectSettingsBus] へ流し込む。
 *
 * `NutPlayerApp.onCreate()` から起動する。`PlaybackService` に持たせると
 * **サービスが動いていない間の設定変更を取り逃す**うえ、方式 B では
 * サービスがエフェクトを知る必要がない（docs/07-audio-dsp.md §9）。
 */
@Singleton
class EffectSettingsApplier @Inject constructor(
    private val repository: AudioEffectRepository,
    private val bus: EffectSettingsBus,
    @ApplicationScope private val scope: CoroutineScope,
) {
    fun start() {
        repository.observeSettings()
            .onEach(bus::publish)
            .launchIn(scope)
    }
}
