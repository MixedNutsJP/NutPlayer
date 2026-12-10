package com.mixednuts.nutplayer.domain.model

/**
 * 音源の形式。
 *
 * **「鳴らせるか」はここでは決めない**（docs/adr/0070 決定10）。
 * 再生できる形式はプラットフォームで違う（Windows は miniaudio、Android は Media3）。
 * AAC は Android では鳴り、Windows では鳴らない。
 */
enum class AudioCodec {
    FLAC,
    MP3,
    /** オフラインで読む（docs/adr/0070 決定6）。サーバは返さない。 */
    WAV,
    /** **Windows では鳴らない。** 一覧には出す（docs/adr/0070 決定10）。 */
    AAC,
    UNKNOWN,
    ;

    companion object {
        /** サーバの `codec` 文字列から解決する。未知の値は落とさず UNKNOWN にする。 */
        fun fromTag(value: String): AudioCodec = when (value.lowercase()) {
            "flac" -> FLAC
            "mp3", "mp3float" -> MP3
            "wav", "pcm_s16le", "pcm_s24le" -> WAV
            "aac", "alac", "m4a" -> AAC
            else -> UNKNOWN
        }

        /**
         * 拡張子から解決する（オフライン用。docs/adr/0070）。
         *
         * **タグが読めなくても形式だけは分かる。** 読み手を持たない形式を
         * 一覧に出すために要る（決定10）。
         */
        fun fromExtension(extension: String): AudioCodec = when (extension.lowercase()) {
            "flac" -> FLAC
            "mp3" -> MP3
            "wav", "wave" -> WAV
            "m4a", "aac", "mp4" -> AAC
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
