package com.mixednuts.nutplayer.data.preference.model

import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectIntensity
import com.mixednuts.nutplayer.domain.audio.EffectMode
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EqualizerSettings
import com.mixednuts.nutplayer.domain.audio.FilterPosition
import com.mixednuts.nutplayer.domain.audio.GainDb
import com.mixednuts.nutplayer.domain.audio.VefxRack
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 保存形式（docs/05-data-model.md §7、docs/adr/0071 決定7）。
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

    /**
     * まるごと素通しか（docs/adr/0071 決定5）。
     *
     * **`EQ ONLY` は別の欄ではない。** 8つとも深さ 0 のときがそれにあたる。
     */
    @SerialName("bypass") val bypass: Boolean = true,

    // ---- VEFX の深さ。並びは画面と揃える（docs/adr/0071 決定4）----

    @SerialName("echo") val echo: Float = 0f,
    @SerialName("reverb") val reverb: Float = 0f,
    @SerialName("compressor") val compressor: Float = 0f,
    @SerialName("reverb_ex") val reverbEx: Float = 0f,
    @SerialName("chorus") val chorus: Float = 0f,
    @SerialName("flanger") val flanger: Float = 0f,
    @SerialName("gargle") val gargle: Float = 0f,
    @SerialName("distortion") val distortion: Float = 0f,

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
         * **VEFX を8種類の同時掛けにしたので 4**（docs/adr/0071 決定7）。
         *
         * 一致しない値を読んだら既定に戻す。
         *
         * **版を上げたのは読み方を変えたから。** 1種類ぶんの深さを
         * 8つのどれへ入れるかは決めようがなく、推測で復元すると
         * 「設定した覚えのない音」が鳴る。旧い値は**捨てる。**
         */
        const val SCHEMA_VERSION: Int = 4
    }
}

fun EffectSettings.toPayload(): EffectSettingsPayload {
    /*
     * **素通しでも深さは残す。** 素通しに切り替えたときに8本が 0 へ戻ると、
     * 戻したときに合わせ直すことになる（A/B 比較の用を成さない）。
     */
    val rack = vefx.rack
    return EffectSettingsPayload(
        schema = EffectSettingsPayload.SCHEMA_VERSION,
        bypass = vefx.isBypassed,
        echo = rack.echo.value,
        reverb = rack.reverb.value,
        compressor = rack.compressor.value,
        reverbEx = rack.reverbEx.value,
        chorus = rack.chorus.value,
        flanger = rack.flanger.value,
        gargle = rack.gargle.value,
        distortion = rack.distortion.value,
        eqLowDb = equalizer.low.decibels,
        eqLowMidDb = equalizer.lowMid.decibels,
        eqHiMidDb = equalizer.hiMid.decibels,
        eqHiDb = equalizer.hi.decibels,
        filter = filter.value,
        intensity = intensity.value,
    )
}

/**
 * 保存値から復元する。
 *
 * **範囲外は各値オブジェクトが丸める。例外を投げない。**
 * 欄が無ければ既定（深さ 0 ＝ 掛からない）になるので、
 * 新しい深さを足すだけなら版を上げなくてよい（docs/07 §10）。
 */
fun EffectSettingsPayload.toDomain(): EffectSettings = EffectSettings(
    // **素通しでも深さは持って入る。** 戻したときに同じ音になる。
    vefx = storedRack().let { if (bypass) EffectMode.Bypass(it) else EffectMode.Active(it) },
    equalizer = EqualizerSettings(
        low = GainDb.of(eqLowDb),
        lowMid = GainDb.of(eqLowMidDb),
        hiMid = GainDb.of(eqHiMidDb),
        hi = GainDb.of(eqHiDb),
    ),
    filter = FilterPosition.of(filter),
    intensity = EffectIntensity.of(intensity),
)

private fun EffectSettingsPayload.storedRack(): VefxRack = VefxRack(
    echo = EffectAmount.of(echo),
    reverb = EffectAmount.of(reverb),
    compressor = EffectAmount.of(compressor),
    reverbEx = EffectAmount.of(reverbEx),
    chorus = EffectAmount.of(chorus),
    flanger = EffectAmount.of(flanger),
    gargle = EffectAmount.of(gargle),
    distortion = EffectAmount.of(distortion),
)
