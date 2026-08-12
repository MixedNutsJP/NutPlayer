package com.mixednuts.nutplayer.domain.audio

/**
 * 音声の出し方（docs/adr/0035）。
 *
 * Android 版は WASAPI を持たないので [Shared] 相当しかない。
 * この列挙が意味を持つのは Windows 版だけだが、
 * **[EffectSettings] と一緒に扱う値なので domain に置く。**
 */
enum class AudioOutputMode {

    /** 既定。他のアプリと音を混ぜられる。EQ も音量も効く。 */
    Shared,

    /**
     * 共有のまま加工を挟まない。**条件が揃ったときだけ**ビットパーフェクトになる
     * （APO・レート一致・音量 100%・他ストリーム無し）。
     */
    SharedBitPerfect,

    /**
     * 機器を占有する。要求した形式を扱えなければ**開くこと自体が失敗する**ので、
     * 成立したかどうかが機械的に分かる。
     */
    ExclusiveBitPerfect,
    ;

    /**
     * ビットパーフェクトを狙うモードか。
     *
     * **true のとき EQ / VEFX / Filter は強制的に OFF になる**（docs/adr/0035 決定2）。
     * 加工した時点でビットパーフェクトではないため、両立する余地は無い。
     */
    val isBitPerfect: Boolean
        get() = this != Shared
}

/**
 * 出力モードを踏まえた実効設定を返す。
 *
 * BP のときは [EffectSettings.Default]（全段バイパス）に落とす。
 * `Default` は「入力をそのまま出力へ写す」経路そのものなので、
 * **BP のために新しい仕組みを足す必要が無い**（docs/07-audio-dsp.md §1）。
 */
fun EffectSettings.forOutputMode(mode: AudioOutputMode): EffectSettings =
    if (mode.isBitPerfect) EffectSettings.Default else this
