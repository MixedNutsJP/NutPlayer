package com.mixednuts.nutplayer.tag

/**
 * MP3 の音声そのものから、レート・チャンネル数・長さを出す（docs/adr/0070 決定6）。
 *
 * **タグには書かれていない。** ID3v2 が無い MP3 でもここは読める。
 *
 * ```
 * [11bit] 同期語（全部 1）
 * [2bit]  版    [2bit] 層    [1bit] CRC
 * [4bit]  ビットレート番号   [2bit] レート番号
 * [1bit]  詰め物            [1bit] 私用
 * [2bit]  チャンネル様式    …
 * ```
 *
 * ## 長さの出し方が2通りある
 *
 * - **可変ビットレート（VBR）**: `Xing` / `Info` 枠にフレーム数が書いてある。**これが正確**
 * - **固定ビットレート（CBR）**: 枠が無い。音声の大きさ ÷ ビットレートで割り出す
 *
 * **VBR を CBR として割ると長さが大きく外れる**（最初のフレームのビットレートで
 * 全体を割ることになるため）。枠を先に探す。
 */
object MpegAudioHeader {

    data class Audio(
        val sampleRateHz: Int,
        val channels: Int,
        val bitrateKbps: Int,
        val durationSeconds: Double?,
    )

    /**
     * [data] の [from] 以降から最初の妥当なフレームを探して読む。
     *
     * [audioBytes] は音声部分の大きさ（ファイル全体から ID3 を引いたもの）。
     * CBR の長さを割り出すのに使う。
     */
    fun parse(data: ByteArray, from: Int, audioBytes: Long): Audio? {
        val at = findSync(data, from) ?: return null

        val header = (0 until 4).fold(0) { acc, i -> (acc shl 8) or (data[at + i].toInt() and 0xFF) }

        val versionBits = (header ushr 19) and 0x3
        val layerBits = (header ushr 17) and 0x3
        val bitrateIndex = (header ushr 12) and 0xF
        val rateIndex = (header ushr 10) and 0x3
        val channelMode = (header ushr 6) and 0x3

        val version = MpegVersion.of(versionBits) ?: return null
        // 層は III（MP3）だけを見る。I / II は本ライブラリに無い。
        if (layerBits != LAYER_III_BITS) return null

        val sampleRateHz = version.sampleRates.getOrNull(rateIndex)?.takeIf { it > 0 } ?: return null
        val bitrateKbps = version.bitrates.getOrNull(bitrateIndex)?.takeIf { it > 0 } ?: return null
        val channels = if (channelMode == MODE_MONO) 1 else 2

        val samplesPerFrame = version.samplesPerFrame

        val duration = variableBitrateFrames(data, at, version, channelMode)
            ?.let { frames -> frames.toDouble() * samplesPerFrame / sampleRateHz }
            ?: audioBytes.takeIf { it > 0L }?.let { it * 8.0 / (bitrateKbps * 1000.0) }

        return Audio(
            sampleRateHz = sampleRateHz,
            channels = channels,
            bitrateKbps = bitrateKbps,
            durationSeconds = duration?.takeIf { it > 0.0 },
        )
    }

    /**
     * 同期語（`0xFF` + 上位3ビット）を探す。
     *
     * **闇雲に探さない。** タグの残骸がたまたま `0xFF` で始まることがあるので、
     * [SEARCH_LIMIT] までで諦める。見つからなければ「読めない」とする方が、
     * ファイルの中ほどの偶然を掴むよりよい。
     */
    private fun findSync(data: ByteArray, from: Int): Int? {
        val last = minOf(data.size - 4, from + SEARCH_LIMIT)
        return (from..last).firstOrNull { at ->
            (data[at].toInt() and 0xFF) == 0xFF && (data[at + 1].toInt() and 0xE0) == 0xE0
        }
    }

    /**
     * `Xing` / `Info` 枠のフレーム数。無ければ null（＝ CBR とみなす）。
     *
     * 枠はフレームの先頭から決まった位置にあり、**位置は版とチャンネル様式で変わる。**
     */
    private fun variableBitrateFrames(
        data: ByteArray,
        frameAt: Int,
        version: MpegVersion,
        channelMode: Int,
    ): Long? {
        val offset = frameAt + 4 + version.sideInfoBytes(channelMode)
        if (offset + 12 > data.size) return null

        val tag = String(data, offset, 4, Charsets.US_ASCII)
        if (tag != "Xing" && tag != "Info") return null

        val flags = uint32(data, offset + 4) ?: return null
        // 下位ビットが「フレーム数を持っているか」。無ければ割り出せない。
        if ((flags and 0x1) == 0) return null

        return uint32(data, offset + 8)?.takeIf { it > 0 }?.toLong()
    }

    private fun uint32(data: ByteArray, offset: Int): Int? {
        if (offset + 4 > data.size) return null
        return (0 until 4).fold(0) { acc, i -> (acc shl 8) or (data[offset + i].toInt() and 0xFF) }
    }

    /** MPEG の版。**レートもビットレート表も版で変わる。** */
    private enum class MpegVersion(
        val sampleRates: List<Int>,
        val bitrates: List<Int>,
        val samplesPerFrame: Int,
    ) {
        /** MPEG 1。 */
        V1(
            sampleRates = listOf(44_100, 48_000, 32_000),
            bitrates = listOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0),
            samplesPerFrame = 1_152,
        ),

        /** MPEG 2。 */
        V2(
            sampleRates = listOf(22_050, 24_000, 16_000),
            bitrates = listOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0),
            samplesPerFrame = 576,
        ),

        /**
         * MPEG 2.5（非公式だが広く使われている）。
         *
         * ビットレート表は V2 と同じだが、**`V2.bitrates` を参照しない。**
         * 列挙の初期化順に依存する書き方になり、並べ替えた瞬間に null で落ちる。
         */
        V2_5(
            sampleRates = listOf(11_025, 12_000, 8_000),
            bitrates = listOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0),
            samplesPerFrame = 576,
        ),
        ;

        /** `Xing` 枠までの距離。版とチャンネル様式で変わる。 */
        fun sideInfoBytes(channelMode: Int): Int = when {
            this == V1 && channelMode == MODE_MONO -> 17
            this == V1 -> 32
            channelMode == MODE_MONO -> 9
            else -> 17
        }

        companion object {
            fun of(bits: Int): MpegVersion? = when (bits) {
                0 -> V2_5
                2 -> V2
                3 -> V1
                // 1 は予約。妥当なフレームではない。
                else -> null
            }
        }
    }

    private const val LAYER_III_BITS = 1
    private const val MODE_MONO = 3

    /**
     * 同期語を探す範囲。**先頭から 64KB まで。**
     * ID3 を飛ばした直後にあるはずで、これ以上先なら読めないと判断する。
     */
    private const val SEARCH_LIMIT = 64 * 1024
}
