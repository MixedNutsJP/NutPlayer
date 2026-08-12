package com.mixednuts.nutplayer.domain.audio

/**
 * IIDX の4バンド。中央が 0 dB で、上下にブースト / カットする。
 *
 * `List<EqualizerBand>` にしないのは、バンド構成が設計定数になったため
 * （docs/adr/0013）。List だと「3バンドの設定」「Low が2回入った設定」が
 * 型として作れてしまう。
 *
 * 中心周波数と Q はここに持たない。それは DSP 側の設計定数であり、
 * ユーザーが選ぶ値ではない（docs/07-audio-dsp.md §4）。
 */
data class EqualizerSettings(
    val low: GainDb,
    val lowMid: GainDb,
    val hiMid: GainDb,
    val hi: GainDb,
) {
    fun scaledBy(intensity: EffectIntensity): EqualizerSettings = EqualizerSettings(
        low = low.scaledBy(intensity),
        lowMid = lowMid.scaledBy(intensity),
        hiMid = hiMid.scaledBy(intensity),
        hi = hi.scaledBy(intensity),
    )

    val isFlat: Boolean
        get() = low == GainDb.Flat &&
            lowMid == GainDb.Flat &&
            hiMid == GainDb.Flat &&
            hi == GainDb.Flat

    companion object {
        val Flat: EqualizerSettings = EqualizerSettings(
            low = GainDb.Flat,
            lowMid = GainDb.Flat,
            hiMid = GainDb.Flat,
            hi = GainDb.Flat,
        )
    }
}
