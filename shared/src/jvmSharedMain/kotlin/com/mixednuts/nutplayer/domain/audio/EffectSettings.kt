package com.mixednuts.nutplayer.domain.audio

/**
 * エフェクト設定一式。IIDX の SOUND 設定に対応する（docs/adr/0013）。
 *
 * プリセット名は持たない。値とプリセット名が食い違う状態を作れてしまうため、
 * 表示用のラベルは**現在値からの派生**として UI 層で解決する。
 */
data class EffectSettings(
    /**
     * VEFX（docs/adr/0071 決定5）。
     *
     * **8種類が同時に掛かる。** [EffectMode.Bypass] だけが別物で、
     * EQ と Filter も通さない。`EQ ONLY` は「8つとも深さ 0」で表す。
     */
    val vefx: EffectMode,
    val equalizer: EqualizerSettings,
    val filter: FilterPosition,
    /**
     * 各パラメータへ掛かる係数。**出力音量ではない**（docs/adr/0014）。
     * 信号に掛けるのではなく [resolved] で設定値へ畳む。
     */
    val intensity: EffectIntensity,
) {
    /**
     * 音を一切加工しないか。
     *
     * [EffectMode.Bypass] は EQ と Filter もバイパスする定義なので、
     * それだけで素通しになる。
     */
    val isTransparent: Boolean
        get() = vefx.isBypassed

    /**
     * 効果量を各パラメータへ畳んだ実効設定。**DSP はこれだけを見る。**
     *
     * 畳んだ結果の [intensity] を [EffectIntensity.Full] に落とすので**冪等**になり、
     * 二重適用が事故として起こり得ない（`resolved().resolved() == resolved()`）。
     *
     * UI は畳む前の値を持ち続ける。実効値を表示すると、効果量を下げた瞬間に
     * 全スライダーが動いて見えてしまう。
     */
    fun resolved(): EffectSettings = when {
        // 既定値。ここで copy すると設定変更のたびに無駄なゴミが出る。
        intensity.isFull -> this
        // 深さ 0 の VEFX を回すより、素通しの高速パスへ落とす方が正しい。
        intensity.isZero -> Default
        else -> EffectSettings(
            vefx = vefx.scaledBy(intensity),
            equalizer = equalizer.scaledBy(intensity),
            filter = filter.scaledBy(intensity),
            intensity = EffectIntensity.Full,
        )
    }

    companion object {
        val Default: EffectSettings = EffectSettings(
            vefx = EffectMode.Bypass(),
            equalizer = EqualizerSettings.Flat,
            filter = FilterPosition.Bypass,
            intensity = EffectIntensity.Full,
        )
    }
}
