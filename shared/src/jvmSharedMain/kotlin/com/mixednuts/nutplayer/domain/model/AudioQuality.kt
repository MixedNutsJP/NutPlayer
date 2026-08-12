package com.mixednuts.nutplayer.domain.model

enum class AudioCodec {
    FLAC,
    MP3,
    UNKNOWN,
    ;

    companion object {
        /** サーバの `codec` 文字列から解決する。未知の値は落とさず UNKNOWN にする。 */
        fun fromTag(value: String): AudioCodec = when (value.lowercase()) {
            "flac" -> FLAC
            "mp3", "mp3float" -> MP3
            else -> UNKNOWN
        }
    }
}

/**
 * 音源のスペック。
 *
 * [isHighResolution] は音源側の性質であり、端末が実際にその品質で出力しているかとは
 * 別物である点に注意（多くの端末は内部で 48kHz にリサンプルする）。
 * UI では音源スペックとして表示し、出力の実際は謳わない。
 */
data class AudioQuality(
    val codec: AudioCodec,
    val sampleRateHz: Int,
    /** MP3 など量子化ビット数の概念を持たない形式では null。 */
    val bitDepth: Int?,
    val channels: Int,
    val bitrateKbps: Int?,
) {
    /**
     * 48kHz 超、または 24bit 以上をハイレゾとする（docs/01-overview.md 用語）。
     *
     * この定義を永続化せず都度算出しているのは、規則を変えたときに
     * 再同期なしで挙動を変えられるようにするため。
     */
    val isHighResolution: Boolean
        get() = sampleRateHz > STANDARD_SAMPLE_RATE_HZ || (bitDepth ?: STANDARD_BIT_DEPTH) >= HIGH_RES_BIT_DEPTH

    private companion object {
        const val STANDARD_SAMPLE_RATE_HZ = 48_000
        const val STANDARD_BIT_DEPTH = 16
        const val HIGH_RES_BIT_DEPTH = 24
    }
}
