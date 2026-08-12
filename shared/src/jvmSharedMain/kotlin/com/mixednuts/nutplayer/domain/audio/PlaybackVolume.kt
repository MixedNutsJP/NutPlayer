package com.mixednuts.nutplayer.domain.audio

/**
 * 再生音量（docs/adr/0048）。0.0 が無音、1.0 が原音そのまま。
 *
 * **生の `Float` で持ち回らない。** 範囲外の値を作れてしまい、
 * 「1.0 を超える指定」がどこかで歪みになる。ここで閉じ込める。
 *
 * ビットパーフェクトのときに 1.0 へ落とす規則も、値の側に持たせる
 * （[forOutputMode]）。呼び出し側が毎回思い出す作りにしない。
 */
@JvmInline
value class PlaybackVolume private constructor(val value: Float) {

    /** 画面に出す百分率。 */
    val percent: Int get() = (value * 100).toInt()

    val isMuted: Boolean get() = value <= 0f

    /**
     * 出力モードに合わせた音量。
     *
     * **ビットパーフェクトでは必ず原音そのまま**（docs/adr/0035 決定2）。
     * 標本に係数を掛けた時点でビットパーフェクトではなくなる。
     * EQ を強制 OFF にするのと同じ理由で、音量調整も効かせない。
     */
    fun forOutputMode(mode: AudioOutputMode): PlaybackVolume =
        if (mode.isBitPerfect) Full else this

    override fun toString(): String = "$percent%"

    companion object {

        val Full: PlaybackVolume = PlaybackVolume(1f)

        val Muted: PlaybackVolume = PlaybackVolume(0f)

        /** 範囲外は丸める。**例外を投げない**（つまみの端で落ちる方が困る）。 */
        fun of(value: Float): PlaybackVolume =
            PlaybackVolume(if (value.isNaN()) 1f else value.coerceIn(0f, 1f))
    }
}
