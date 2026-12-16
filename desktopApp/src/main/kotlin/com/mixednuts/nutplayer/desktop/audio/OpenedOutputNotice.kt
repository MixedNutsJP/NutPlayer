package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.audio.AudioOutputMode

/**
 * 出力を開いたことを記録へ残す1行（docs/adr/0083 決定3・4）。
 *
 * ```
 * AUDIO [スピーカー (…), 96000Hz, 2ch, Shared, 960 frames（10.0ms）, 機器=48000Hz/32bit, 変換=あり]
 * ```
 *
 * **機器が受け取っている形式も書く。** 音が出ないときに最初に知りたい情報で、
 * ここに無いと切り分けが始められない。
 *
 * **変換が挟まっていること自体は警告にしない。** Windows の「既定の形式」が
 * 音源と違うだけで、サウンド設定を揃えれば消える。**毎回出る警告は読み飛ばされる。**
 *
 * ## 要求レートと比べない
 *
 * かつてここには「要求したレートと実際のレートが違えば警告」という検査があったが、
 * `nut_output_sample_rate` が返すのは**こちらが書いている形式**で、
 * どの経路を通っても**要求値と一致する**。**一生発火しない検査だった**（docs/adr/0083 背景）。
 *
 * 比べる相手は [OutputStatus.nativeSampleRateHz]（機器が受け取っている形式）。
 * **判定は [OutputStatus.verdictFor] に任せ、物差しを2本持たない。**
 */
data class OpenedOutputNotice(
    val text: String,
    val isWarning: Boolean,
) {

    companion object {

        /**
         * 開いた形を1行にする。
         *
         * **ビット深度は判定へ渡さない**（docs/adr/0083 決定4）。開く時点では
         * 音源のビット深度を持っていない（[WasapiAudioOutput.open] が受けるのは
         * レートとチャンネル数だけ）。深度まで含めた判定は画面側が持つ。
         */
        fun of(
            status: OutputStatus,
            channelCount: Int,
            mode: AudioOutputMode,
            periodFrames: Int,
        ): OpenedOutputNotice {
            val line = "AUDIO [${status.deviceName}," +
                " ${status.streamSampleRateHz}Hz, ${channelCount}ch, $mode," +
                " $periodFrames frames（${periodMillis(status, periodFrames)}ms）," +
                " ${describeDevice(status)}," +
                " 変換=${if (status.isEngineConverting) "あり" else "なし"}]"

            val blocked = blockingObstacles(status, mode)
                ?: return OpenedOutputNotice(text = line, isWarning = false)

            return OpenedOutputNotice(
                text = "$line  !! BP 不成立: ${blocked.joinToString(", ") { it.name }}",
                isWarning = true,
            )
        }

        private fun periodMillis(status: OutputStatus, periodFrames: Int): String =
            if (status.streamSampleRateHz > 0) {
                "%.1f".format(periodFrames * 1000.0 / status.streamSampleRateHz)
            } else {
                "?"
            }

        /** 機器が受け取っている形式。読めなければ**「分からない」と言う**（不明を一致にしない）。 */
        private fun describeDevice(status: OutputStatus): String =
            if (status.nativeSampleRateHz > 0) {
                "機器=${status.nativeSampleRateHz}Hz/${status.nativeBitDepth}bit"
            } else {
                "機器=不明"
            }

        /**
         * 警告を出す理由。**出さないなら null。**
         *
         * ビットパーフェクトを謳っていない [AudioOutputMode.Shared] では、
         * 変換が挟まっていても**正常**なので黙る。
         */
        private fun blockingObstacles(
            status: OutputStatus,
            mode: AudioOutputMode,
        ): List<BitPerfectObstacle>? {
            if (mode == AudioOutputMode.Shared) return null
            val verdict = status.verdictFor(
                sourceSampleRateHz = status.streamSampleRateHz,
                sourceBitDepth = null,
            )
            return (verdict as? BitPerfectVerdict.Blocked)?.obstacles
        }
    }
}
