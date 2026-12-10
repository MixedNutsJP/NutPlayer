package com.mixednuts.nutplayer.domain.audio

/**
 * 8種類の VEFX と、それぞれの深さ（docs/adr/0071 決定4）。
 *
 * **同時に掛かる。** [ADR-0013](../../../../../../../../docs/adr/0013-model-effects-after-iidx-vefx.md)
 * の「同時に1種類だけ」は ADR-0071 が破棄した。
 *
 * ## なぜ8つの名前付きフィールドにするか
 *
 * `Map<VefxKind, EffectAmount>` にすると**キーの欠落が実行時まで分からない**
 * （docs/06-coding-standards.md §1）。名前で持てば、
 * 足したときにコンパイラが [scaledBy] と [isSilent] の実装漏れを指摘する。
 *
 * ## 並びは画面と揃える
 *
 * 画面は `ECHO REVERB COMPRESSOR REVERB EX CHORUS FLANGER GARGLE DISTORTION`。
 * **信号が流れる順とは違う**（docs/adr/0071 決定3）。
 * 信号の順は [VefxStage][com.mixednuts.nutplayer.dsp.VefxStage] が決める。
 */
data class VefxRack(
    val echo: EffectAmount = EffectAmount.Zero,
    val reverb: EffectAmount = EffectAmount.Zero,
    val compressor: EffectAmount = EffectAmount.Zero,
    val reverbEx: EffectAmount = EffectAmount.Zero,
    val chorus: EffectAmount = EffectAmount.Zero,
    val flanger: EffectAmount = EffectAmount.Zero,
    val gargle: EffectAmount = EffectAmount.Zero,
    val distortion: EffectAmount = EffectAmount.Zero,
) {
    /**
     * どれも掛かっていないか。**これが `EQ ONLY` にあたる**（docs/adr/0071 決定5）。
     *
     * 別の状態を作らない。8つとも 0 であることがそのまま意味になる。
     */
    val isSilent: Boolean
        get() = echo.isZero && reverb.isZero && compressor.isZero && reverbEx.isZero &&
            chorus.isZero && flanger.isZero && gargle.isZero && distortion.isZero

    /** 効果量を織り込む（docs/adr/0014）。**全部の深さに掛かる。** */
    fun scaledBy(intensity: EffectIntensity): VefxRack = VefxRack(
        echo = echo.scaledBy(intensity),
        reverb = reverb.scaledBy(intensity),
        compressor = compressor.scaledBy(intensity),
        reverbEx = reverbEx.scaledBy(intensity),
        chorus = chorus.scaledBy(intensity),
        flanger = flanger.scaledBy(intensity),
        gargle = gargle.scaledBy(intensity),
        distortion = distortion.scaledBy(intensity),
    )

    companion object {

        /** 何も掛かっていない。 */
        val Silent: VefxRack = VefxRack()
    }
}

/**
 * 加工するのか、まるごと素通しするのか（docs/adr/0071 決定5）。
 *
 * **真偽値を足さない。** `Bypass` なのに深さが入っている、という
 * 無意味な状態を型として作れないようにする（旧 `Vefx` の KDoc と同じ理由）。
 */
sealed interface EffectMode {

    /**
     * つまみの位置。**素通し中も覚えている。**
     *
     * 素通しに切り替えたときに 0 へ落とすと、戻したときに
     * 8本を合わせ直すことになる。A/B 比較のための素通しなのに、
     * **戻したら同じ音にならない**のでは用を成さない。
     */
    val rack: VefxRack

    /**
     * 全部素通し。**EQ と Filter も通さない**（docs/adr/0013）。
     *
     * 加工前の音との A/B 比較に使う。実装都合ではなく機能
     * （docs/07-audio-dsp.md §1）。
     *
     * [rack] は**覚えているだけで掛からない。** 掛かる値を見る側は
     * [effectiveRack] を読む。
     */
    data class Bypass(override val rack: VefxRack = VefxRack.Silent) : EffectMode

    /** VEFX・EQ・Filter が効く。[rack] がすべて 0 なら `EQ ONLY` と同じ。 */
    data class Active(override val rack: VefxRack) : EffectMode

    /** 効果量を織り込む（docs/adr/0014）。**覚えている値にも掛ける。** */
    fun scaledBy(intensity: EffectIntensity): EffectMode = when (this) {
        is Bypass -> Bypass(rack.scaledBy(intensity))
        is Active -> Active(rack.scaledBy(intensity))
    }

    /**
     * **実際に掛かる** VEFX。DSP はこれだけを見る。
     *
     * 素通しなら無音の束。[rack]（覚えている位置）と取り違えないこと。
     */
    val effectiveRack: VefxRack
        get() = when (this) {
            is Bypass -> VefxRack.Silent
            is Active -> rack
        }

    /** 素通しか。**`==` で比べない**（覚えている位置が違うと別物になる）。 */
    val isBypassed: Boolean get() = this is Bypass
}
