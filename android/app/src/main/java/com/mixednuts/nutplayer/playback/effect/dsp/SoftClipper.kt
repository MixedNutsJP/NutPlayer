package com.mixednuts.nutplayer.playback.effect.dsp

import kotlin.math.abs
import kotlin.math.sign

/**
 * 出力の頭打ち処理。
 *
 * **なぜ自動プリアンプをやめたか（2026-08-01 に実機で判明）**
 *
 * 当初は線形段の合成応答からピークを推定し、その分だけ全体を下げていた
 * （HeadroomEstimator）。理屈の上ではクリップしないが、**ブーストとして機能しない**。
 * 低域を +12 dB 上げると全体が -12 dB 下がるため、
 * 「低域は元のまま、他が全部小さくなる」という体感になる。
 *
 * 実際の音楽が全帯域で同時にフルスケールになることはまずないので、
 * 最悪ケースを前提に 12 dB 捨てるのは代償が大きすぎた。
 *
 * 代わりに**実際に超えたサンプルだけ**を丸める。
 * [THRESHOLD] 以下は完全に素通しなので、通常の音量では一切影響しない。
 */
class SoftClipper {

    /**
     * `u / (1 + u)` は 0 で傾き 1、無限大で 1 に漸近する。
     * しきい値で傾きが連続するため、歪みが耳につかない。除算1回で済む。
     */
    fun process(sample: Float): Float {
        val magnitude = abs(sample)
        if (magnitude <= THRESHOLD) return sample

        val excess = (magnitude - THRESHOLD) / HEADROOM
        val compressed = THRESHOLD + HEADROOM * (excess / (1f + excess))
        return sign(sample) * compressed
    }

    private companion object {
        /**
         * **[OutputLimiter] の天井と同じ値にする。**
         *
         * ここを天井より低くすると、リミッターが正しく抑えた通常のピークまで
         * 波形整形を受けてしまい、常時 5% 前後の歪みが乗る（テストで検出した）。
         * 同じ値にしておけば、リミッターが取りこぼした瞬間だけ働く。
         */
        const val THRESHOLD = 0.98f

        const val HEADROOM = 1f - THRESHOLD
    }
}
