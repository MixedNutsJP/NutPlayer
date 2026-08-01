package com.mixednuts.nutplayer.domain.audio

/**
 * IIDX の VEFX。**同時に掛かるのは1種類だけ**（docs/adr/0013）。
 *
 * 深さを [Modulated] の各バリアントが持つのは、`VefxSelection(kind, depth)` のように
 * 分けると「[Off] なのに深さ 70%」という無意味な状態が型として作れてしまうため
 * （docs/06-coding-standards.md §1.5）。
 *
 * ECHO / REVERB / REVERB EX は**あえて含めていない**。
 * 型に入れると「選べるのに効かない」が正当な状態になってしまう。
 * 追加時は data class を1つ足すだけでよく、`when` の網羅性が漏れを指摘する
 * （手順は docs/07-audio-dsp.md §10）。
 */
sealed interface Vefx {

    /**
     * 効果量を織り込んだ値（docs/adr/0014）。
     *
     * `when` ではなく各バリアントの実装にしているのは、種別を足したときに
     * **コンパイラが実装漏れを指摘する**ため。
     */
    fun scaledBy(intensity: EffectIntensity): Vefx

    /** すべてバイパス。EQ と Filter も通さないため、加工前との A/B 比較に使える。 */
    data object Off : Vefx {
        override fun scaledBy(intensity: EffectIntensity): Vefx = this
    }

    /** VEFX 段だけバイパス。EQ と Filter は有効。 */
    data object EqOnly : Vefx {
        override fun scaledBy(intensity: EffectIntensity): Vefx = this
    }

    /** 深さを持つ側の束ね。 */
    sealed interface Modulated : Vefx {
        val depth: EffectAmount
    }

    data class Chorus(override val depth: EffectAmount) : Modulated {
        override fun scaledBy(intensity: EffectIntensity): Vefx = copy(depth.scaledBy(intensity))
    }

    data class Flanger(override val depth: EffectAmount) : Modulated {
        override fun scaledBy(intensity: EffectIntensity): Vefx = copy(depth.scaledBy(intensity))
    }

    data class Distortion(override val depth: EffectAmount) : Modulated {
        override fun scaledBy(intensity: EffectIntensity): Vefx = copy(depth.scaledBy(intensity))
    }

    data class Compressor(override val depth: EffectAmount) : Modulated {
        override fun scaledBy(intensity: EffectIntensity): Vefx = copy(depth.scaledBy(intensity))
    }

    /**
     * IIDX の GARGLE。**内部仕様は非公開のため振幅変調としての近似**
     * （docs/07-audio-dsp.md §7.5）。
     */
    data class Gargle(override val depth: EffectAmount) : Modulated {
        override fun scaledBy(intensity: EffectIntensity): Vefx = copy(depth.scaledBy(intensity))
    }
}
