package com.mixednuts.nutplayer.dsp

/**
 * DSP が扱う PCM の形。
 *
 * バッファはこの上限で**構築時に1度だけ確保**し、レートやチャンネル数が変わっても
 * 作り直さない。再割り当てを避けることで var を1つも使わずに済む（docs/06 §7.2）。
 */
object EffectFormat {

    /** 実ライブラリは全曲ステレオだが、安全側に取る。 */
    const val MAX_CHANNELS: Int = 8

    /**
     * **時間・空間系の遅延線だけ、チャンネル数の上限を分ける**
     * （docs/adr/0071、docs/07-audio-dsp.md §10）。
     *
     * ECHO の 1.5 秒を [MAX_CHANNELS] ぶん取ると 192 kHz で **9.2 MB**、
     * REVERB と REVERB EX を足すと 24 MB を超える。
     *
     * 音楽ファイルは実質ステレオで、8ch はもともと EQ のような
     * 軽い段のための余裕だった。**時間系は 2ch ぶんだけ確保する。**
     *
     * 3ch 以上の音源では時間系を素通しにする。
     * **黙って一部のチャンネルにだけ掛けない**（定位が壊れる）。
     */
    const val DELAY_MAX_CHANNELS: Int = 2

    /** 遅延線の長さを決めるための上限。実測の最大は 96 kHz。 */
    const val MAX_SAMPLE_RATE: Int = 192_000
}
