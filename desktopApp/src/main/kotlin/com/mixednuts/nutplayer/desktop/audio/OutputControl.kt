package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.audio.AudioOutputMode
import kotlinx.coroutines.flow.StateFlow

/**
 * どの機器へ、どの方式で出すか（docs/adr/0049）。
 *
 * `deviceId` が空なら**特定の機器を選んでいない**＝ Windows の既定に追随する。
 */
data class OutputSettings(
    val deviceId: String,
    val mode: AudioOutputMode,
) {
    companion object {
        val Default: OutputSettings = OutputSettings(deviceId = "", mode = AudioOutputMode.Shared)
    }
}

/**
 * **実際に開けた形**（docs/adr/0049）。
 *
 * 要求と結果を分けて持つ。共有モードでは Windows のミキサーが形式を決めるので、
 * 「48kHz を要求した」ことと「48kHz で出ている」ことは別。
 * ビットパーフェクトを謳うなら、[nativeSampleRateHz] が音源と一致していることが根拠になる。
 */
data class OutputStatus(
    val deviceName: String,
    val isExclusive: Boolean,
    /** ここへ書き込んでいる形式。音源のレートがそのまま来る。 */
    val streamSampleRateHz: Int,
    /** 機器が受け取っている形式。共有モードでは上と違うことがある。 */
    val nativeSampleRateHz: Int,
    val nativeBitDepth: Int,
) {
    /** レートが素通りしているか。**違えばリサンプルが挟まっている。** */
    val isPassthrough: Boolean get() = streamSampleRateHz == nativeSampleRateHz

    /**
     * **本当にビットパーフェクトか**（docs/adr/0049）。
     *
     * 排他モードで開けたことは根拠にならない。miniaudio の排他モードは
     * **Windows の「既定の形式」を無条件に使う**ので、要求と違うレートで開き、
     * 内部でリサンプルすることがある（実測：TOPPING は常に 192kHz）。
     *
     * 量子化ビット数も見る。機器が 16bit で受けるなら、24bit の音源は削られる。
     */
    fun isBitPerfectFor(sourceSampleRateHz: Int, sourceBitDepth: Int?): Boolean =
        isExclusive &&
            nativeSampleRateHz == sourceSampleRateHz &&
            (sourceBitDepth == null || nativeBitDepth >= sourceBitDepth)
}

/**
 * 出力の選択（docs/adr/0049）。
 *
 * [VolumeControl] と同じく **desktop 固有**。Android 版は端末が出力先を決めるので、
 * 共有の `PlaybackController` には載せない。
 */
interface OutputControl {

    val outputSettings: StateFlow<OutputSettings>

    /** いま開けている出力。何も鳴らしていなければ null。 */
    val outputStatus: StateFlow<OutputStatus?>

    /** 選べる機器。[refreshDevices] を呼ぶまで空。 */
    val devices: StateFlow<List<AudioDevice>>

    /** 開けなかったときの理由。読んだら消える類ではなく、次の成功まで残る。 */
    val outputError: StateFlow<String?>

    /**
     * 機器を数え直す。**一覧を出すたびに呼ぶ。** 抜き差しで変わる。
     * 音声デバイスは開かないので、再生中に呼んでよい。
     */
    fun refreshDevices()

    fun selectOutput(settings: OutputSettings)
}
