package com.mixednuts.nutplayer.playback.effect

import com.mixednuts.nutplayer.domain.audio.EffectSettings
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * UI とオーディオスレッドの**唯一の境界**（docs/07-audio-dsp.md §9）。
 *
 * オーディオスレッドでロックを取ると、優先度の低いスレッドに待たされて
 * バッファアンダーラン（音飛び）になる。[AtomicReference] なら
 * `val` のまま安全に公開でき、読みは1バッファに1回だけなのでコストも無視できる。
 *
 * 積む値は全フィールドが `val` の不変オブジェクトなので、
 * 部分構築されたものが見える危険がない。
 *
 * インターフェースを切っていないのは、実装が1つでテストでも実物をそのまま使えるため。
 * 1メソッドの委譲しかしない抽象は持たない（docs/06 §2.1）。
 */
@Singleton
class EffectSettingsBus @Inject constructor() {

    private val reference = AtomicReference(EffectSettings.Default)

    fun publish(settings: EffectSettings) {
        reference.set(settings)
    }

    fun current(): EffectSettings = reference.get()
}
