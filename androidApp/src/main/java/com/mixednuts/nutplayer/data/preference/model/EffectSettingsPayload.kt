package com.mixednuts.nutplayer.data.preference.model

import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectIntensity
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EqualizerSettings
import com.mixednuts.nutplayer.domain.audio.FilterPosition
import com.mixednuts.nutplayer.domain.audio.GainDb
import com.mixednuts.nutplayer.domain.audio.Vefx
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 保存形式（docs/05-data-model.md §7）。
 *
 * domain の sealed interface をそのまま直列化するとポリモーフィック設定が要り、
 * 種別追加で互換が壊れやすい。保存用の平坦な型を分けて持つ。
 *
 * すべてのフィールドに既定値があるため、項目を増やしても既存の値は読める。
 */
@Serializable
data class EffectSettingsPayload(
    /**
     * **既定値を持たせない。**
     *
     * kotlinx.serialization は既定値と同じフィールドを書き出さないため、
     * `= SCHEMA_VERSION` にすると schema が常に省略され、
     * 読み出し時にどんな古いデータでも現行スキーマとして通ってしまう
     * （実機の保存内容が `{"vefx":"EQ_ONLY","eq_low_db":10.6}` になっていた）。
     * 必須にすることで、欠けているデータは復号に失敗して既定へ落ちる。
     */
    @SerialName("schema") val schema: Int,
    @SerialName("vefx") val vefx: String = VEFX_OFF,
    @SerialName("vefx_depth") val vefxDepth: Float = 0f,
    @SerialName("eq_low_db") val eqLowDb: Float = 0f,
    @SerialName("eq_low_mid_db") val eqLowMidDb: Float = 0f,
    @SerialName("eq_hi_mid_db") val eqHiMidDb: Float = 0f,
    @SerialName("eq_hi_db") val eqHiDb: Float = 0f,
    @SerialName("filter") val filter: Float = 0f,
    @SerialName("intensity") val intensity: Float = 1f,
) {
    companion object {
        /**
         * v1 のミリベル形式が 1。IIDX 準拠へ置き換えたので 2。
         * 出力音量を効果量へ置き換えたので 3（docs/adr/0014）。
         * 一致しない値を読んだら既定に戻す。
         */
        const val SCHEMA_VERSION: Int = 3

        const val VEFX_OFF: String = "OFF"
        const val VEFX_EQ_ONLY: String = "EQ_ONLY"
        const val VEFX_CHORUS: String = "CHORUS"
        const val VEFX_FLANGER: String = "FLANGER"
        const val VEFX_DISTORTION: String = "DISTORTION"
        const val VEFX_COMPRESSOR: String = "COMPRESSOR"
        const val VEFX_GARGLE: String = "GARGLE"
    }
}

fun EffectSettings.toPayload(): EffectSettingsPayload = EffectSettingsPayload(
    schema = EffectSettingsPayload.SCHEMA_VERSION,
    vefx = vefx.storedName(),
    vefxDepth = (vefx as? Vefx.Modulated)?.depth?.value ?: 0f,
    eqLowDb = equalizer.low.decibels,
    eqLowMidDb = equalizer.lowMid.decibels,
    eqHiMidDb = equalizer.hiMid.decibels,
    eqHiDb = equalizer.hi.decibels,
    filter = filter.value,
    intensity = intensity.value,
)

/**
 * 保存値から復元する。
 *
 * **未知の vefx は OFF に落とし、EQ / Filter / 効果量は保持する。**
 * 全体を捨てると、新しい種別を保存した版から旧版へ戻したときに
 * EQ 設定まで消えてしまう（前方互換）。
 */
fun EffectSettingsPayload.toDomain(): EffectSettings = EffectSettings(
    vefx = toVefx(vefx, EffectAmount.of(vefxDepth)),
    equalizer = EqualizerSettings(
        low = GainDb.of(eqLowDb),
        lowMid = GainDb.of(eqLowMidDb),
        hiMid = GainDb.of(eqHiMidDb),
        hi = GainDb.of(eqHiDb),
    ),
    filter = FilterPosition.of(filter),
    intensity = EffectIntensity.of(intensity),
)

private fun Vefx.storedName(): String = when (this) {
    Vefx.Off -> EffectSettingsPayload.VEFX_OFF
    Vefx.EqOnly -> EffectSettingsPayload.VEFX_EQ_ONLY
    is Vefx.Chorus -> EffectSettingsPayload.VEFX_CHORUS
    is Vefx.Flanger -> EffectSettingsPayload.VEFX_FLANGER
    is Vefx.Distortion -> EffectSettingsPayload.VEFX_DISTORTION
    is Vefx.Compressor -> EffectSettingsPayload.VEFX_COMPRESSOR
    is Vefx.Gargle -> EffectSettingsPayload.VEFX_GARGLE
}

private fun toVefx(name: String, depth: EffectAmount): Vefx = when (name) {
    EffectSettingsPayload.VEFX_EQ_ONLY -> Vefx.EqOnly
    EffectSettingsPayload.VEFX_CHORUS -> Vefx.Chorus(depth)
    EffectSettingsPayload.VEFX_FLANGER -> Vefx.Flanger(depth)
    EffectSettingsPayload.VEFX_DISTORTION -> Vefx.Distortion(depth)
    EffectSettingsPayload.VEFX_COMPRESSOR -> Vefx.Compressor(depth)
    EffectSettingsPayload.VEFX_GARGLE -> Vefx.Gargle(depth)
    // OFF と未知の値。将来の種別を保存した端末から戻しても他の設定は残す。
    else -> Vefx.Off
}
