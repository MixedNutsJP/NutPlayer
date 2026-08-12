package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.audio.AudioOutputMode

/**
 * 出力先の列挙と、開けるかどうかを確かめる（docs/adr/0049）。
 *
 * ```
 * ./gradlew :desktopApp:probeDevices
 * ```
 *
 * **音は鳴らない。** デバイスは開くが、先詰めが溜まるまで回し始めない作りなので
 * （docs/adr/0034）、1フレームも書かなければ無音のまま閉じる。
 *
 * 見たいのは5つ。
 *
 * 1. **機器が並ぶか。** 識別子が取れない機器は選ばせられない
 * 2. **識別子を指定して開けるか。** 保存した選択を次の起動で引き当てられるか
 * 3. **排他モードが開けるか。** 機器が形式を扱えなければ失敗する（docs/adr/0035 決定4）
 * 4. **機器が受け取る形式。** 共有モードでは Windows のミキサーが決める
 * 5. **共有 BP で関門をいくつ越えられるか。** レート・APO・変換・主音量の4つ
 *    （docs/adr/0052）。機器によってどこで落ちるかが違う
 */
object OutputProbe {

    @JvmStatic
    fun main(args: Array<String>) {
        println("nutaudio: ${NutAudioLibrary.version}")

        val devices = AudioDevices.list()
        println("--- 機器 ---")
        devices.forEachIndexed { index, device ->
            println(
                "  [$index] ${device.name}" +
                    (if (device.isDefault && device.id.isNotEmpty()) "（既定）" else "") +
                    (if (device.id.isEmpty()) "" else "\n        id=${device.id}"),
            )
        }
        if (devices.size <= 1) {
            println("  !! 実体の機器が1つも取れていない")
            return
        }

        devices.forEach { device ->
            println("--- ${device.name} ---")
            RATES.forEach { rate ->
                AudioOutputMode.entries.forEach { mode -> report(device, rate, mode) }
            }
        }
    }

    private fun report(device: AudioDevice, sampleRateHz: Int, mode: AudioOutputMode) {
        val opened = WasapiAudioOutput.open(
            sampleRateHz = sampleRateHz,
            channelCount = CHANNELS,
            mode = mode,
            deviceId = device.id,
        )

        if (opened == null) {
            // 排他はここで落ちるのが正常なこともある。**黙って共有へ落とさない**根拠。
            println("  ${label(mode)} ${sampleRateHz}Hz  → 開けない")
            return
        }

        opened.use {
            /*
             * **選んだ機器が実際に開いたか**を名前で確かめる。
             * 識別子の引き当てが外れると、黙って既定のデバイスが開く。
             */
            val matched = device.id.isEmpty() || opened.deviceName == device.name

            /*
             * **開けたことは BP の根拠にならない**（docs/adr/0049）。
             * 判定は画面と同じ [OutputStatus.verdictFor] に任せる。ここで独自に
             * 組み立てると、片方だけ基準が古いまま残る（docs/adr/0052）。
             */
            val status = OutputStatus.of(opened)
            val verdict = status.verdictFor(sampleRateHz, ASSUMED_SOURCE_BITS)

            println(
                "  ${label(mode)} ${sampleRateHz}Hz  → 機器 ${opened.nativeSampleRateHz}Hz " +
                    "${opened.nativeBitDepth}bit / 排他=${opened.isExclusive}" +
                    " / RAW=${opened.isRaw} / 変換=${opened.isEngineConverting}" +
                    " / 主音量=${opened.endpointVolume?.let { v -> "%.2f".format(v) } ?: "不明"}" +
                    when (verdict) {
                        BitPerfectVerdict.Achieved -> " / BP 成立"
                        is BitPerfectVerdict.Blocked ->
                            " / **BP 不成立**（${verdict.obstacles.joinToString("・") { it.label }}）"
                    } +
                    (if (matched) "" else " / !! 別の機器が開いた: ${opened.deviceName}"),
            )
        }
    }

    private fun label(mode: AudioOutputMode): String = when (mode) {
        AudioOutputMode.Shared -> "共有   "
        AudioOutputMode.SharedBitPerfect -> "共有BP "
        AudioOutputMode.ExclusiveBitPerfect -> "排他BP "
    }

    /** 実ライブラリに実際にある代表的なレート（docs/01-overview.md §4）。 */
    private val RATES = listOf(44_100, 48_000, 96_000)

    private const val CHANNELS = 2

    /** ハイレゾは 24bit。**16bit で受ける機器では削られる。** */
    private const val ASSUMED_SOURCE_BITS = 24
}
