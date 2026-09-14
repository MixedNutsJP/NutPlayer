package com.mixednuts.nutplayer.desktop.ui.component

import com.mixednuts.nutplayer.domain.model.AudioQuality

/**
 * 曲のまわりに出す短い文字列。
 *
 * 画面ごとに書くと**同じ曲が面によって違う長さで出る。**
 * 揃えたいのは見た目なので、組み立てを1箇所に置く。
 */
object TrackText {

    fun duration(seconds: Double): String {
        val total = seconds.toLong()
        return "%d:%02d".format(total / 60, total % 60)
    }

    /**
     * 音源の形式。`FLAC 44.1kHz 16bit` の形。
     *
     * **出力の実際ではない**（それは再生バーが出す。→ ADR-0049）。
     * 量子化ビット数を持たない形式（MP3）では `bit` の段を出さない。
     */
    fun quality(quality: AudioQuality): String = listOfNotNull(
        quality.codec.name,
        kilohertz(quality.sampleRateHz),
        quality.bitDepth?.let { "${it}bit" },
    ).joinToString(" ")

    private fun kilohertz(hz: Int): String =
        if (hz % 1000 == 0) "${hz / 1000}kHz" else "%.1fkHz".format(hz / 1000.0)
}
