package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.audio.EffectSettings
import kotlinx.coroutines.flow.StateFlow

/**
 * 効果（EQ / Filter / VEFX）の設定（docs/adr/0051）。
 *
 * [VolumeControl] / [OutputControl] と同じく **desktop 固有**。
 * Android 版は設定画面から `SettingsRepository` 経由で変えており、
 * 再生の口（`PlaybackController`）には載せていない。こちらもそれに倣う。
 *
 * **信号処理そのものは `shared` の `EffectChain`。** ここは値の出し入れだけを持つ。
 */
interface EffectControl {

    val effects: StateFlow<EffectSettings>

    /**
     * いま効果が掛かるか。
     *
     * **ビットパーフェクトのときは掛からない**（docs/adr/0035 決定2）。
     * 値は保持したまま、掛からないことだけを見せる。
     */
    val effectsApply: StateFlow<Boolean>

    fun setEffects(settings: EffectSettings)
}
