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

        /*
         * **同居の確認を先にやる。** 共有 BP の `MATCH_FORMAT` は
         * 「他に誰も鳴らしていない」ときしか通らない。形式を開き直す試験を
         * 先に走らせると、閉じた直後の余韻でここが変換へ落ち、
         * **測りたかった条件を測れない**（実際に踏んだ）。
         */
        coexistence(devices.first { it.id.isNotEmpty() })

        devices.forEach { device ->
            println("--- ${device.name} ---")
            RATES.forEach { rate ->
                AudioOutputMode.entries.forEach { mode -> report(device, rate, mode) }
            }
        }
    }

    /**
     * **他の音と同居できるか**（docs/adr/0052）。
     *
     * 共有と名乗る以上、鳴らしている最中でも他のアプリが同じ機器を開けなければ
     * 嘘になる。「共有 BP で鳴らしていると YouTube が鳴らない」という報告を
     * 切り分けるために、**両方向**を試す。
     *
     * - 先に開いた側が後から来た側を締め出していないか
     * - 先に他の音が鳴っているときに開けるか
     *
     * 排他は締め出すのが**正しい**（機器を占有するのが目的）。見たいのは共有 BP。
     */
    private fun coexistence(device: AudioDevice) {
        println("--- 同居（${device.name}） ---")

        // **共有 BP を先頭で測る。** 前の試験の余韻で変換へ落ちるのを避ける。
        val order = listOf(
            AudioOutputMode.SharedBitPerfect,
            AudioOutputMode.Shared,
            AudioOutputMode.ExclusiveBitPerfect,
        )
        order.forEach { mode ->
            val first = WasapiAudioOutput.open(RATES.first(), CHANNELS, mode, device.id)
            if (first == null) {
                println("  ${label(mode)} → そもそも開けない")
                return@forEach
            }
            /*
             * **どう開けたのかも出す。** 共有 BP は開けても
             * 「変換に落ちた」ことがあり、そのときは同居できて当たり前になる。
             * 開けた／開けないだけ見ていると、条件の違う2つを比べてしまう。
             */
            val how = "RAW=${first.isRaw} 変換=${first.isEngineConverting}" +
                " 機器=${first.nativeSampleRateHz}Hz"

            val second = first.use {
                // 後から来る「別のアプリ」に見立てる。**素の共有で開く。**
                WasapiAudioOutput.open(48_000, CHANNELS, AudioOutputMode.Shared, device.id)
            }
            second?.close()

            println(
                "  ${label(mode)}（$how）を開いた後に素の共有を開く → " +
                    if (second != null) "開けた（同居できる）" else "**開けない（締め出している）**",
            )

            /*
             * **共有 BP はエンジンの形式を変えない**（docs/adr/0052 決定2）。
             * だから同居できる代わりに、Windows の「既定の形式」が音源と
             * 違えば変換が挟まる。直し方はサウンド設定なので、そう言う。
             */
            if (mode == AudioOutputMode.SharedBitPerfect && first.isEngineConverting) {
                println(
                    "    → 変換が挟まっている。サウンド設定の「既定の形式」が" +
                        "${first.nativeSampleRateHz}Hz で、音源の ${RATES.first()}Hz と違うため。" +
                        "揃えれば共有のまま成立する（占有したいなら排他）",
                )
            }
        }

        val other = WasapiAudioOutput.open(48_000, CHANNELS, AudioOutputMode.Shared, device.id)
        if (other == null) {
            println("  !! 素の共有が開けない。この先の判定は当てにならない")
            return
        }
        other.use {
            AudioOutputMode.entries.forEach { mode ->
                val late = WasapiAudioOutput.open(RATES.first(), CHANNELS, mode, device.id)
                late?.close()
                println(
                    "  素の共有が鳴っている状態で ${label(mode)} を開く → " +
                        if (late != null) "開けた" else "**開けない**",
                )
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
                        is BitPerfectVerdict.Achieved ->
                            if (verdict.tolerated.isEmpty()) {
                                " / BP 成立"
                            } else {
                                // **許容したものは黙らない。** 成立と不成立の間を隠さない。
                                " / BP 成立（許容: ${verdict.tolerated.joinToString("・") { it.label }}）"
                            }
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
