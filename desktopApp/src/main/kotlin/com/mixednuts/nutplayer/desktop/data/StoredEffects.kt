package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectIntensity
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EqualizerSettings
import com.mixednuts.nutplayer.domain.audio.FilterPosition
import com.mixednuts.nutplayer.domain.audio.GainDb
import com.mixednuts.nutplayer.domain.audio.Vefx
import kotlinx.serialization.Serializable

/**
 * 効果設定の保存形（docs/adr/0051）。
 *
 * **domain の型をそのまま直列化しない。** `Vefx` は sealed で、
 * `GainDb` などは private コンストラクタの value class。
 * 直列化の都合が domain に染み出すのを避ける（[ADR-0037](../../../../../../../docs/adr/0037-draw-the-shared-module-boundary.md) と同じ考え方）。
 *
 * **読み込みは何が入っていても落ちない。** 手で書き換えた設定ファイルや、
 * 古い版が書いた値でアプリが起動しなくなるのは割に合わない。
 * 未知の種別は素通し（[Vefx.Off]）へ、範囲外は各値オブジェクトが丸める。
 */
@Serializable
data class StoredEffects(
    val vefx: String = VEFX_OFF,
    /** VEFX の深さ 0.0〜1.0。深さを持たない種別では使わない。 */
    val depth: Float = 0.5f,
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
        vefx = vefxOf(vefx, EffectAmount.of(depth)),
        equalizer = EqualizerSettings(
            low = GainDb.of(low),
            lowMid = GainDb.of(lowMid),
            hiMid = GainDb.of(hiMid),
            hi = GainDb.of(hi),
        ),
        filter = FilterPosition.of(filter),
        intensity = EffectIntensity.of(intensity),
    )

    companion object {

        const val VEFX_OFF = "OFF"
        const val VEFX_EQ_ONLY = "EQ_ONLY"
        const val VEFX_CHORUS = "CHORUS"
        const val VEFX_FLANGER = "FLANGER"
        const val VEFX_DISTORTION = "DISTORTION"
        const val VEFX_COMPRESSOR = "COMPRESSOR"
        const val VEFX_GARGLE = "GARGLE"

        fun of(settings: EffectSettings): StoredEffects = StoredEffects(
            vefx = nameOf(settings.vefx),
            // 深さを持たない種別のときは、前の深さを潰さないよう既定を残す。
            depth = (settings.vefx as? Vefx.Modulated)?.depth?.value ?: 0.5f,
            low = settings.equalizer.low.decibels,
            lowMid = settings.equalizer.lowMid.decibels,
            hiMid = settings.equalizer.hiMid.decibels,
            hi = settings.equalizer.hi.decibels,
            filter = settings.filter.value,
            intensity = settings.intensity.value,
        )

        /** **未知の名前は素通しへ落とす。** 例外を投げると起動できなくなる。 */
        fun vefxOf(name: String, depth: EffectAmount): Vefx = when (name) {
            VEFX_EQ_ONLY -> Vefx.EqOnly
            VEFX_CHORUS -> Vefx.Chorus(depth)
            VEFX_FLANGER -> Vefx.Flanger(depth)
            VEFX_DISTORTION -> Vefx.Distortion(depth)
            VEFX_COMPRESSOR -> Vefx.Compressor(depth)
            VEFX_GARGLE -> Vefx.Gargle(depth)
            else -> Vefx.Off
        }

        /**
         * 種別の名前。`when` を網羅させるので、`Vefx` に種別を足したときに
         * **ここの漏れをコンパイラが指摘する**（docs/07-audio-dsp.md §10）。
         */
        fun nameOf(vefx: Vefx): String = when (vefx) {
            Vefx.Off -> VEFX_OFF
            Vefx.EqOnly -> VEFX_EQ_ONLY
            is Vefx.Chorus -> VEFX_CHORUS
            is Vefx.Flanger -> VEFX_FLANGER
            is Vefx.Distortion -> VEFX_DISTORTION
            is Vefx.Compressor -> VEFX_COMPRESSOR
            is Vefx.Gargle -> VEFX_GARGLE
        }

        /** 画面に並べる順。**素通しを先頭に置く**（A/B 比較の起点になるため）。 */
        val NAMES: List<String> = listOf(
            VEFX_OFF, VEFX_EQ_ONLY, VEFX_CHORUS, VEFX_FLANGER,
            VEFX_DISTORTION, VEFX_COMPRESSOR, VEFX_GARGLE,
        )
    }
}
