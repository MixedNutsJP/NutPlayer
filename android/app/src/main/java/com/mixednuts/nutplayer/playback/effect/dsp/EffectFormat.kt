package com.mixednuts.nutplayer.playback.effect.dsp

/**
 * DSP が扱う PCM の形。
 *
 * バッファはこの上限で**構築時に1度だけ確保**し、レートやチャンネル数が変わっても
 * 作り直さない。再割り当てを避けることで var を1つも使わずに済む（docs/06 §7.2）。
 */
object EffectFormat {

    /** 実ライブラリは全曲ステレオだが、安全側に取る。 */
    const val MAX_CHANNELS: Int = 8

    /** 遅延線の長さを決めるための上限。実測の最大は 96 kHz。 */
    const val MAX_SAMPLE_RATE: Int = 192_000
}
