package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectIntensity
import com.mixednuts.nutplayer.domain.audio.EffectMode
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EqualizerSettings
import com.mixednuts.nutplayer.domain.audio.FilterPosition
import com.mixednuts.nutplayer.domain.audio.GainDb
import com.mixednuts.nutplayer.domain.audio.VefxRack
import kotlinx.serialization.Serializable

/**
 * 効果設定の保存形（docs/adr/0051、docs/adr/0071 決定7）。
 *
 * **domain の型をそのまま直列化しない。** `EffectMode` は sealed で、
 * `GainDb` などは private コンストラクタの value class。
 * 直列化の都合が domain に染み出すのを避ける（[ADR-0037](../../../../../../../docs/adr/0037-draw-the-shared-module-boundary.md) と同じ考え方）。
 *
 * **読み込みは何が入っていても落ちない。** 手で書き換えた設定ファイルや、
 * 古い版が書いた値でアプリが起動しなくなるのは割に合わない。
 * 範囲外は各値オブジェクトが丸める。
 *
 * ## 旧い保存値は捨てる（docs/adr/0071 決定7）
 *
 * 1種類ぶんの深さを8つのどれへ入れるかは**決めようがない。**
 * 推測で復元すると「設定した覚えのない音」が鳴る。
 * 古い形（`vefx` と `depth`）は**読まずに既定へ落とす。**
 * EQ と Filter の値は欄が同じなのでそのまま残る。
 */
@Serializable
data class StoredEffects(
    /**
     * まるごと素通しか（docs/adr/0071 決定5）。
     *
     * **`EQ ONLY` は別の欄ではない。** 8つとも深さ 0 のときがそれにあたる。
     */
    val bypass: Boolean = true,

    // ---- VEFX の深さ。並びは画面と揃える（docs/adr/0071 決定4）----

    val echo: Float = 0f,
    val reverb: Float = 0f,
    val compressor: Float = 0f,
    val reverbEx: Float = 0f,
    val chorus: Float = 0f,
    val flanger: Float = 0f,
    val gargle: Float = 0f,
    val distortion: Float = 0f,

    val low: Float = 0f,
    val lowMid: Float = 0f,
    val hiMid: Float = 0f,
    val hi: Float = 0f,
    /** -1.0 ローパス全開 〜 0.0 バイパス 〜 +1.0 ハイパス全開。 */
    val filter: Float = 0f,
    /** 効果量。**出力音量ではない**（docs/adr/0014）。 */
    val intensity: Float = 1f,
) {
    fun toDomain(): EffectSettings = EffectSettings(
        // **素通しでも深さは持って入る。** 戻したときに同じ音になる。
        vefx = storedRack().let { if (bypass) EffectMode.Bypass(it) else EffectMode.Active(it) },
        equalizer = EqualizerSettings(
            low = GainDb.of(low),
            lowMid = GainDb.of(lowMid),
            hiMid = GainDb.of(hiMid),
            hi = GainDb.of(hi),
        ),
        filter = FilterPosition.of(filter),
        intensity = EffectIntensity.of(intensity),
    )

    /** 範囲外は [EffectAmount] が丸める。**例外を投げない。** */
    private fun storedRack(): VefxRack = VefxRack(
        echo = EffectAmount.of(echo),
        reverb = EffectAmount.of(reverb),
        compressor = EffectAmount.of(compressor),
        reverbEx = EffectAmount.of(reverbEx),
        chorus = EffectAmount.of(chorus),
        flanger = EffectAmount.of(flanger),
        gargle = EffectAmount.of(gargle),
        distortion = EffectAmount.of(distortion),
    )

    companion object {

        fun of(settings: EffectSettings): StoredEffects {
            /*
             * **素通しでも深さは残す。** 素通しに切り替えたときに
             * 8本のつまみが全部 0 へ戻ると、戻したときに作り直すことになる。
             */
            val rack = settings.vefx.rack
            return StoredEffects(
                bypass = settings.vefx.isBypassed,
                echo = rack.echo.value,
                reverb = rack.reverb.value,
                compressor = rack.compressor.value,
                reverbEx = rack.reverbEx.value,
                chorus = rack.chorus.value,
                flanger = rack.flanger.value,
                gargle = rack.gargle.value,
                distortion = rack.distortion.value,
                low = settings.equalizer.low.decibels,
                lowMid = settings.equalizer.lowMid.decibels,
                hiMid = settings.equalizer.hiMid.decibels,
                hi = settings.equalizer.hi.decibels,
                filter = settings.filter.value,
                intensity = settings.intensity.value,
            )
        }
    }
}
