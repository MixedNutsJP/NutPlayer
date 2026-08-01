package com.mixednuts.nutplayer.playback.effect.dsp

import kotlin.math.exp

/**
 * 出力段のリミッター。
 *
 * **なぜ波形整形（SoftClipper）だけでは足りないか（2026-08-01 に実機で判明）**
 *
 * 「MAX まで上げると音が割れる」という指摘を受けた。
 * SoftClipper は**その瞬間の振幅を折り曲げる**ので、深く効かせると倍音が生まれる。
 * これが「割れ」として聞こえる。
 *
 * リミッターは代わりに**ゲインを下げる**。波形の形を変えないので歪みが生まれない。
 *
 * **ただし、ゲインが1周期の中で動くとそれ自体が歪みになる。**
 * 実測しながら作り直した記録:
 *
 * | 検波の方式 | 実測 THD | 何が起きたか |
 * |---|---|---|
 * | ゲインを時定数で追う | 2.1% | ゲインが波形の周期で揺れた |
 * | 瞬時アタック + 減衰 | 1.4% | 天井を超える区間で頭が平らになった |
 * | アタック 10 ms の包絡 | 2.2% | 包絡が山と谷を往復して波打った |
 * | **瞬時アタック + ホールド + 解放** | **目標 < 0.5%** | 山から山までゲインが動かない |
 *
 * ホールドが要点。山で瞬時に上げ、次の山が来るまで**値を保つ**ので、
 * 1周期の中でゲインが完全に一定になる。
 *
 * 素材が [CEILING] を超えない限り一切動かないため、通常の音量では影響しない。
 */
class OutputLimiter {

    private val envelope = FloatArray(1)
    private val holdRemaining = IntArray(1)
    private val holdSamples = IntArray(1)
    private val release = FloatArray(1)

    fun configure(sampleRateHz: Int) {
        holdSamples[0] = (HOLD_SECONDS * sampleRateHz).toInt()
        release[0] = exp(-1.0 / (RELEASE_SECONDS * sampleRateHz)).toFloat()
    }

    fun reset() {
        envelope[0] = 0f
        holdRemaining[0] = 0
    }

    /**
     * このフレームに掛けるゲイン。[peak] はチャンネル間の最大振幅。
     *
     * アタックが瞬時なので**オーバーシュートが出ない**。
     * SoftClipper は数値誤差に対する最後の砦としてのみ働く。
     */
    fun nextGain(peak: Float): Float {
        val level = when {
            peak >= envelope[0] -> {
                holdRemaining[0] = holdSamples[0]
                peak
            }
            holdRemaining[0] > 0 -> {
                holdRemaining[0] = holdRemaining[0] - 1
                envelope[0]
            }
            else -> envelope[0] * release[0]
        }
        envelope[0] = level

        return if (level > CEILING) CEILING / level else 1f
    }

    private companion object {
        /**
         * SoftClipper のしきい値（0.98）より**わずかに低く**する。
         * 同じ値にすると出力が常にしきい値へ張り付き、
         * 折り曲げ処理が効きっぱなしになって歪む（THD 3.7% だった）。
         */
        const val CEILING = 0.95f

        /**
         * 山から次の山までゲインを保つ時間。
         * 最低音（20 Hz）の1周期 50 ms を賄える長さにする。
         */
        const val HOLD_SECONDS = 0.050

        /** 大きな音の後に音量が戻るまでの時間。短いとポンピングが目立つ。 */
        const val RELEASE_SECONDS = 0.150
    }
}
