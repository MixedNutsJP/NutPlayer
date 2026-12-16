package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.audio.AudioOutputMode
import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EqualizerSettings
import com.mixednuts.nutplayer.domain.audio.GainDb
import com.mixednuts.nutplayer.domain.audio.PlaybackVolume
import com.mixednuts.nutplayer.domain.audio.EffectMode
import com.mixednuts.nutplayer.domain.audio.VefxRack
import com.mixednuts.nutplayer.domain.audio.forOutputMode
import com.mixednuts.nutplayer.dsp.EffectChain
import java.nio.file.Path

/**
 * 音声経路の疎通確認。**アプリの機能ではなく検証用の入口**（docs/adr/0034）。
 *
 * ```
 * ./gradlew :desktopApp:probeAudio -Pfile=<path> [-Pmode=shared|shared-bp|exclusive] [-Peffects=on] [-Pvolume=0.5]
 * ```
 *
 * `-Pvolume` は 0.0〜1.0。**BP では要求に関わらず原音そのまま**になる
 * （docs/adr/0035 決定2）ので、落としたかどうかを出力に出す。
 *
 * `-Peffects=on` は **`shared` の EffectChain を実際に通す**（EQ を両端まで振り、
 * VEFX に CHORUS を噛ませる）。Android 版と同じ DSP が Windows でも実時間で
 * 回り切ることを確かめるためのもので、音の趣味ではない。
 *
 * 見るのは「デバイスが開けたか」「何フレーム流れたか」「アンダーランが出たか」の3つ。
 * **アンダーランが 0 でないなら供給が追いついていない。**
 */
object AudioProbe {

    @JvmStatic
    fun main(args: Array<String>) {
        println("nutaudio: ${NutAudioLibrary.version}")

        val path = args.getOrNull(0)?.takeIf { it.isNotBlank() }?.let(Path::of)
            ?: error("再生するファイルを引数で渡すこと")

        val mode = when (args.getOrNull(1)) {
            "exclusive" -> AudioOutputMode.ExclusiveBitPerfect
            "shared-bp" -> AudioOutputMode.SharedBitPerfect
            else -> AudioOutputMode.Shared
        }

        val settings = if (args.getOrNull(2) == "on") HEAVY_EFFECTS else EffectSettings.Default

        // 音量（docs/adr/0048）。**耳で確かめるための入口**で、既定は原音そのまま。
        val volume = args.getOrNull(3)?.takeIf { it.isNotBlank() }?.toFloatOrNull()
            ?.let { PlaybackVolume.of(it) }
            ?: PlaybackVolume.Full

        val source = MiniAudioFileSource.open(path)
            ?: error("開けない音源: $path")

        source.use {
            val seconds = source.totalFrames.toDouble() / source.sampleRateHz
            println(
                "音源: ${source.sampleRateHz} Hz / ${source.channelCount} ch / " +
                    "${source.totalFrames} フレーム (${"%.1f".format(seconds)} 秒)",
            )

            val output = WasapiAudioOutput.open(source.sampleRateHz, source.channelCount, mode)
                ?: error(
                    "デバイスを開けない（mode=$mode）。" +
                        "排他モードは機器が形式を扱えなければ失敗する（docs/adr/0035）",
                )

            output.use {
                println("出力: ${output.deviceName}")
                println("      ${output.sampleRateHz} Hz / ${output.channelCount} ch / mode=$mode")

                /*
                 * **比べる相手は機器が受け取っている形式**（docs/adr/0083 決定5）。
                 * `output.sampleRateHz` は**こちらが書いている形式**で、
                 * 要求値と必ず一致するため、比べても一生出ない。
                 */
                val status = OutputStatus.of(output)
                println(
                    "      機器 ${status.nativeSampleRateHz} Hz / ${status.nativeBitDepth} bit" +
                        " / 変換=${if (status.isEngineConverting) "あり" else "なし"}",
                )
                if (!status.isPassthrough) {
                    println("      !! 機器が受け取っている形式と違う。エンジンがリサンプルしている")
                }
                println("効果: ${describe(settings, mode)}")

                /*
                 * **BP では要求に関わらず原音そのまま**（docs/adr/0035 決定2）。
                 * 落としたことを黙らせず、要求と実際の両方を出す。
                 */
                val applied = volume.forOutputMode(mode)
                output.setVolume(applied)
                println(
                    "音量: 要求 $volume → 実際 ${output.volume}" +
                        if (applied != volume) "（BP なので原音そのまま）" else "",
                )

                measure(source, settings, mode)

                // runToEnd が最後に drain() するので、ここで待つ必要は無い。
                val pump = AudioPump(source, output)
                pump.configure(settings, mode)
                val result = pump.runToEnd()

                println("書き込み: ${result.framesWritten} フレーム")
                println("再生済み: ${output.framesPlayed} フレーム")

                // **供給中のアンダーランだけを見る。** 音源が尽きた後は書き手がいないので
                // コールバックが空振りするのは当たり前で、指標にならない。
                println("アンダーラン（供給中）: ${result.underrunCount} 回")

                /*
                 * **リングの枯渇とは別物**（docs/adr/0050 の追記）。
                 * リングが潤沢でも、再生スレッドが周期内に返せなければ機器は途切れる。
                 * アンダーランが 0 でも音が切れる、という報告を切り分けるための数。
                 */
                if (output.isExclusive) {
                    println("締切落ち: ${output.lateEventCount} 回 / 周期 ${output.bufferFrames} フレーム")
                }
                println(if (result.underrunCount == 0L) "OK" else "!! 供給が追いついていない")
            }
        }
    }

    /**
     * **実際に出力へ渡る波形の振幅を測る。**
     *
     * フレーム数が進んでいるのに聞こえない、という切り分けのため。
     * ここが 0 に近ければ経路のどこかで無音になっており、
     * 正常な値が出ていれば疑うのは出口（機器・音量）側になる。
     *
     * **曲の全体に散らして測る。** 1点だけ測ると出だしの無音を拾って
     * 「無音だ」と誤診する（実際にやった）。
     *
     * 測ったぶんは読み進めてしまうので、最後に先頭へ戻す。
     */
    private fun measure(source: MiniAudioFileSource, settings: EffectSettings, mode: AudioOutputMode) {
        val buffer = FloatArray(WINDOW_FRAMES * source.channelCount)
        val chain = EffectChain().apply { configure(settings.forOutputMode(mode), source.sampleRateHz) }

        val peaks = (0 until WINDOW_COUNT).map { index ->
            val at = source.totalFrames * index / WINDOW_COUNT
            if (!source.seekToFrame(at)) return@map 0f

            val read = source.read(buffer, WINDOW_FRAMES)
            if (read <= 0) return@map 0f

            chain.process(buffer, read, source.channelCount)
            (0 until read * source.channelCount).maxOf { kotlin.math.abs(buffer[it]) }
        }

        val peak = peaks.max()
        val peakDb = if (peak > 0f) 20 * kotlin.math.log10(peak.toDouble()) else Double.NEGATIVE_INFINITY
        val silentWindows = peaks.count { it < 1e-4f }

        println(
            "波形: peak=${"%.4f".format(peak)} (${"%.1f".format(peakDb)} dBFS)  " +
                "無音の窓 $silentWindows/$WINDOW_COUNT",
        )
        if (peak < 1e-4f) {
            println("      !! 全域でほぼ無音。出力より手前で消えている")
        } else if (peakDb < -30) {
            println("      !! 小さすぎる。音源自体の水準を疑うこと")
        }

        source.seekToFrame(0L)
    }

    private fun describe(settings: EffectSettings, mode: AudioOutputMode): String {
        if (mode.isBitPerfect) {
            return "BP のため強制 OFF（docs/adr/0035 決定2）"
        }
        val vefx = settings.vefx::class.simpleName
        val equalizer = if (settings.equalizer.isFlat) "flat" else "boosted"
        return "vefx=$vefx eq=$equalizer"
    }

    /** 振幅を測る1つの窓の長さ。88.2kHz で約 46ms。 */
    private const val WINDOW_FRAMES = 4096

    /** 曲全体に散らす窓の数。**1点だけ測ると出だしの無音を拾って誤診する。** */
    private const val WINDOW_COUNT = 24

    /**
     * DSP に実際に仕事をさせる設定。
     *
     * **8種類すべてを掛ける**（docs/adr/0071 決定2）。同時掛けを許したので、
     * 「最も重い経路」は1種類ではなく全部になった。
     * これで間に合わないなら、どの組み合わせでも間に合わない。
     */
    private val HEAVY_EFFECTS = EffectSettings(
        vefx = EffectMode.Active(
            VefxRack(
                echo = EffectAmount.of(0.8f),
                reverb = EffectAmount.of(0.8f),
                compressor = EffectAmount.of(0.8f),
                reverbEx = EffectAmount.of(0.8f),
                chorus = EffectAmount.of(0.8f),
                flanger = EffectAmount.of(0.8f),
                gargle = EffectAmount.of(0.8f),
                distortion = EffectAmount.of(0.8f),
            ),
        ),
        equalizer = EqualizerSettings(
            low = GainDb.of(12f),
            lowMid = GainDb.of(-6f),
            hiMid = GainDb.of(6f),
            hi = GainDb.of(12f),
        ),
        filter = EffectSettings.Default.filter,
        intensity = EffectSettings.Default.intensity,
    )
}
