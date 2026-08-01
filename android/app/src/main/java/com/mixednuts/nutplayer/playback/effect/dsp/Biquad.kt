package com.mixednuts.nutplayer.playback.effect.dsp

/**
 * 双二次フィルタの係数。a0 で正規化済み。
 *
 * 係数と状態を Double で持つのは、96 kHz で 100 Hz のシェルフを組むと極が z=1 に
 * 極めて近くなり、float の直接形では量子化ノイズが可聴域に出るため
 * （docs/07-audio-dsp.md §2）。
 *
 * 中身を差し替えられる配列で持つのは、オーディオスレッドで**割り当てを起こさない**ため。
 * 係数の再計算は確保済みのこの配列へ書き込む（docs/06 §7.2）。
 */
class BiquadCoefficients {

    // 係数はブロック境界で書き換わる。参照は val のまま（docs/06 §7.1）。
    private val b = DoubleArray(3)
    private val a = DoubleArray(2)

    val b0: Double get() = b[0]
    val b1: Double get() = b[1]
    val b2: Double get() = b[2]
    val a1: Double get() = a[0]
    val a2: Double get() = a[1]

    /** 何もしないフィルタ。ゲイン 0 dB やバイパス時に書き込む。 */
    fun setIdentity() {
        set(b0 = 1.0, b1 = 0.0, b2 = 0.0, a0 = 1.0, a1 = 0.0, a2 = 0.0)
    }

    /** a0 で正規化して格納する。 */
    fun set(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) {
        b[0] = b0 / a0
        b[1] = b1 / a0
        b[2] = b2 / a0
        a[0] = a1 / a0
        a[1] = a2 / a0
    }

    fun copyFrom(other: BiquadCoefficients) {
        set(other.b0, other.b1, other.b2, a0 = 1.0, a1 = other.a1, a2 = other.a2)
    }

    /**
     * 極が単位円の内側にあるか。数値が壊れた係数で発振させないための保険。
     */
    val isStable: Boolean
        get() = kotlin.math.abs(a2) < 1.0 && kotlin.math.abs(a1) < 1.0 + a2

    /**
     * 角周波数 [omega]（rad/sample）での振幅の二乗。ヘッドルーム推定で使う。
     */
    fun magnitudeSquaredAt(omega: Double): Double {
        val cos1 = kotlin.math.cos(omega)
        val sin1 = kotlin.math.sin(omega)
        val cos2 = kotlin.math.cos(2.0 * omega)
        val sin2 = kotlin.math.sin(2.0 * omega)

        val numeratorReal = b0 + b1 * cos1 + b2 * cos2
        val numeratorImaginary = b1 * sin1 + b2 * sin2
        val denominatorReal = 1.0 + a1 * cos1 + a2 * cos2
        val denominatorImaginary = a1 * sin1 + a2 * sin2

        val numerator = numeratorReal * numeratorReal + numeratorImaginary * numeratorImaginary
        val denominator =
            denominatorReal * denominatorReal + denominatorImaginary * denominatorImaginary
        return if (denominator == 0.0) 0.0 else numerator / denominator
    }
}

/**
 * 1チャンネル分の遅延素子。**転置直接形 II**（浮動小数点では丸め誤差の蓄積が
 * 直接形 I より小さく、状態が2語で済む）。
 */
class BiquadState {

    // サンプル毎に更新される。オーディオスレッド専有なので同期は不要（docs/06 §7.1）。
    private val z = DoubleArray(2)

    fun reset() {
        z[0] = 0.0
        z[1] = 0.0
    }

    fun process(input: Float, coefficients: BiquadCoefficients): Float {
        val x = input.toDouble()
        val y = coefficients.b0 * x + z[0]
        z[0] = coefficients.b1 * x - coefficients.a1 * y + z[1]
        z[1] = coefficients.b2 * x - coefficients.a2 * y
        return y.toFloat()
    }
}
