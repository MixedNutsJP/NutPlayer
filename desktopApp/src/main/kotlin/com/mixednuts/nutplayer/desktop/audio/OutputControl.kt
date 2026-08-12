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
    /**
     * APO（Windows の音の効果）を迂回できたか（docs/adr/0052）。
     * 排他モードはエンジンを通らないので常に true。
     */
    val isRaw: Boolean,
    /** エンジンに変換させているか。**true ならビットパーフェクトではない。** */
    val isEngineConverting: Boolean,
    /**
     * 機器の主音量。取れなければ null（docs/adr/0052）。
     *
     * **共有モードでは 1.0 でなければビットパーフェクトにならない。**
     * 排他モードはエンジンを通らないので関係しない。
     */
    val endpointVolume: Float?,
) {
    /** レートが素通りしているか。**違えばリサンプルが挟まっている。** */
    val isPassthrough: Boolean get() = streamSampleRateHz == nativeSampleRateHz

    /**
     * **本当にビットパーフェクトか、違うなら何が邪魔しているか**（docs/adr/0049・0052）。
     *
     * 開けたことは根拠にならない。排他モードでも要求と違うレートで開かれることがあり
     * （実測：miniaudio 経由の TOPPING は常に 192kHz）、共有モードは
     * それに加えて APO・エンジンの変換・主音量という3つの関門がある。
     *
     * **成立しない理由を握り潰さない。** 画面に「Bit P?」と出すだけでは、
     * 何を直せば成立するのかが分からない。
     */
    fun verdictFor(sourceSampleRateHz: Int, sourceBitDepth: Int?): BitPerfectVerdict {
        val found = buildList {
            if (nativeSampleRateHz != sourceSampleRateHz) add(BitPerfectObstacle.RATE_MISMATCH)
            if (sourceBitDepth != null && nativeBitDepth < sourceBitDepth) {
                add(BitPerfectObstacle.BIT_DEPTH_TRUNCATED)
            }
            if (isEngineConverting) add(BitPerfectObstacle.ENGINE_CONVERTING)

            /*
             * **APO と主音量は共有モードだけの関門。**
             * 排他モードはエンジンを通らないので、どちらも標本に触れない。
             */
            if (!isExclusive) {
                if (!isRaw) add(BitPerfectObstacle.EFFECTS_APPLIED)
                if (endpointVolume != null && endpointVolume < FULL_VOLUME) {
                    add(BitPerfectObstacle.ENDPOINT_VOLUME)
                }
            }
        }

        val strictness = if (isExclusive) {
            BitPerfectStrictness.STRICT
        } else {
            BitPerfectStrictness.TOLERANT
        }
        val blocking = found.filterNot { strictness.tolerates(it) }

        return if (blocking.isEmpty()) {
            BitPerfectVerdict.Achieved(tolerated = found)
        } else {
            BitPerfectVerdict.Blocked(blocking)
        }
    }

    fun isBitPerfectFor(sourceSampleRateHz: Int, sourceBitDepth: Int?): Boolean =
        verdictFor(sourceSampleRateHz, sourceBitDepth) is BitPerfectVerdict.Achieved

    companion object {

        /**
         * 開けた出力から作る。
         *
         * **判定を1か所に閉じるための入口**（docs/adr/0052）。画面と検証用の入口
         * （[OutputProbe]）が別々に組み立てると、片方だけ古い基準のまま残る。
         */
        fun of(output: WasapiAudioOutput): OutputStatus = OutputStatus(
            deviceName = output.deviceName,
            isExclusive = output.isExclusive,
            streamSampleRateHz = output.sampleRateHz,
            nativeSampleRateHz = output.nativeSampleRateHz,
            nativeBitDepth = output.nativeBitDepth,
            isRaw = output.isRaw,
            isEngineConverting = output.isEngineConverting,
            endpointVolume = output.endpointVolume,
        )

        /**
         * 主音量がここ以上なら「触っていない」とみなす。
         * Windows のスカラは 1.0 が 100%。浮動小数の丸めだけを吸う幅にする。
         */
        private const val FULL_VOLUME = 0.999f
    }
}

/**
 * **どこまでを「ビットパーフェクト」と呼ぶか**（docs/adr/0052 決定7）。
 *
 * 経路によって、利用者が求めているものが違う。排他を選ぶ人は機器へ届く標本が
 * 一致することを求めている。共有を選ぶ人は**他の音と同居することを優先している**
 * ので、Windows が挟むリサンプルまで拒むと成立する場面が無くなる。
 *
 * TuneBrowser も同じ立場を取っている（「なお TuneBrowser での Bit Perfect 再生は、
 * リサンプル処理とビット拡張演算は許容します」）。
 *
 * **許容しても隠さない。** 再生バーには `48kHz → 192kHz` と出たままで、
 * 何が起きているかは目に見える。
 */
enum class BitPerfectStrictness {

    /** 機器へ届く標本が音源と一致してはじめて成立。排他モード。 */
    STRICT,

    /**
     * Windows のリサンプルとビット拡張は許容する。共有モード。
     *
     * **許容しないもの**は加工（APO）・音量・情報が落ちる方向のビット数変更。
     * リサンプルは避けようがないが、これらは避けられる。
     */
    TOLERANT,
    ;

    fun tolerates(obstacle: BitPerfectObstacle): Boolean = when (this) {
        STRICT -> false
        TOLERANT -> obstacle == BitPerfectObstacle.RATE_MISMATCH ||
            obstacle == BitPerfectObstacle.ENGINE_CONVERTING
    }
}

/** ビットパーフェクトが成立しているか（docs/adr/0052）。 */
sealed interface BitPerfectVerdict {

    /**
     * 成立している。
     *
     * [tolerated] は**見つかったが許容したもの**。空とは限らない。
     * 成立と言い切る代わりに、何を目をつぶったかは持ち歩く。
     */
    data class Achieved(val tolerated: List<BitPerfectObstacle> = emptyList()) : BitPerfectVerdict

    /** 成立していない。**理由を必ず持つ**（空の [obstacles] は作らせない）。 */
    data class Blocked(val obstacles: List<BitPerfectObstacle>) : BitPerfectVerdict {
        init {
            require(obstacles.isNotEmpty()) { "成立していない理由が空" }
        }
    }
}

/**
 * ビットパーフェクトを妨げているもの（docs/adr/0052）。
 *
 * [label] はそのまま画面へ出す。**直し方が分かる言い方にする。**
 */
enum class BitPerfectObstacle(val label: String) {
    RATE_MISMATCH("レートが違います"),
    BIT_DEPTH_TRUNCATED("量子化ビット数が足りません"),
    ENGINE_CONVERTING("Windowsが変換しています"),
    EFFECTS_APPLIED("Windowsの音響効果が乗っています"),
    ENDPOINT_VOLUME("機器の音量が 100% ではありません"),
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
