package com.mixednuts.nutplayer.domain.audio

/**
 * エフェクトの値オブジェクト。
 *
 * いずれも **private コンストラクタ + `of()` でクランプ**する。
 * 範囲外を型として作れなくすることで、保存値が壊れていても例外を投げずに済む
 * （docs/adr/0013）。
 */

/** イコライザのゲイン（dB）。ミリベルではない理由は docs/adr/0013。 */
@JvmInline
value class GainDb private constructor(val decibels: Float) {

    fun scaledBy(intensity: EffectIntensity): GainDb = of(decibels * intensity.value)

    companion object {
        const val MAX_ABS_DB: Float = 12f

        val Flat: GainDb = GainDb(0f)

        fun of(decibels: Float): GainDb =
            GainDb(decibels.coerceIn(-MAX_ABS_DB, MAX_ABS_DB))
    }
}

/** VEFX の深さ。0.0（無効）〜1.0（最大）。 */
@JvmInline
value class EffectAmount private constructor(val value: Float) {

    /**
     * 掛かっていないとみなせるか（docs/adr/0071 決定4）。
     *
     * **ここを下回る段は係数を計算せず飛ばす。** 8段を常に回すと、
     * 何も掛けていないときでも 8 段ぶんの CPU を使うことになる。
     *
     * 0 ぴったりで判定しないのは、**つまみで 0 ちょうどを出すのが難しい**ため
     * （[EffectIntensity.isZero] と同じ考え方）。
     */
    val isZero: Boolean get() = value < DEAD_ZONE

    fun scaledBy(intensity: EffectIntensity): EffectAmount = of(value * intensity.value)

    companion object {
        private const val DEAD_ZONE = 0.005f

        val Zero: EffectAmount = EffectAmount(0f)
        val Half: EffectAmount = EffectAmount(0.5f)
        val Max: EffectAmount = EffectAmount(1f)

        fun of(value: Float): EffectAmount = EffectAmount(value.coerceIn(0f, 1f))
    }
}

/**
 * 効果量。EQ・Filter・VEFX の**設定値すべてに掛かる係数**。0.0（無効）〜1.0（設定どおり）。
 *
 * **出力音量ではない**（docs/adr/0014）。
 * 端末の音量ボタンと役割が重複するため、アプリ内に音量つまみは持たない。
 *
 * dB 上で線形に縮めるのが要点。振幅比で混ぜる（Dry/Wet）方式にすると、
 * 素の音が混ざって**カットがほとんど効かなくなる**。
 */
@JvmInline
value class EffectIntensity private constructor(val value: Float) {

    val isFull: Boolean get() = value >= 1f

    /** ここを下回ったら完全バイパス扱いにする。指で 0 ぴったりを出すのは難しい。 */
    val isZero: Boolean get() = value < DEAD_ZONE

    companion object {
        private const val DEAD_ZONE = 0.005f

        val Full: EffectIntensity = EffectIntensity(1f)

        fun of(value: Float): EffectIntensity = EffectIntensity(value.coerceIn(0f, 1f))
    }
}

/**
 * フィルタの位置。-1.0 でローパス全開、0.0 でバイパス、+1.0 でハイパス全開。
 *
 * IIDX の Filter を1本のスライダーで表すための表現（docs/07-audio-dsp.md §5）。
 */
@JvmInline
value class FilterPosition private constructor(val value: Float) {

    /** 中央付近は厳密にバイパスとして扱う。微妙に音が変わるのを避けるため。 */
    val isBypass: Boolean get() = value > -DEAD_ZONE && value < DEAD_ZONE

    fun scaledBy(intensity: EffectIntensity): FilterPosition = of(value * intensity.value)

    /** ローパス側の深さ 0..1。ハイパス側では 0。 */
    val lowPassAmount: Float get() = if (value < -DEAD_ZONE) -value else 0f

    /** ハイパス側の深さ 0..1。ローパス側では 0。 */
    val highPassAmount: Float get() = if (value > DEAD_ZONE) value else 0f

    companion object {
        private const val DEAD_ZONE = 0.02f

        val Bypass: FilterPosition = FilterPosition(0f)

        fun of(value: Float): FilterPosition = FilterPosition(value.coerceIn(-1f, 1f))
    }
}

