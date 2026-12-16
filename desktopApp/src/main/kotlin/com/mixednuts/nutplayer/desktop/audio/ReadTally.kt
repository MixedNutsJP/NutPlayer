package com.mixednuts.nutplayer.desktop.audio

/**
 * 1曲を読み終えたときの実績。**鳴り終わりが本物かを検算する**（docs/adr/0081 決定1）。
 *
 * ```
 * 読めたフレーム < （総フレーム − 読み始めたフレーム）× [SHORT_RATIO]  → 異常
 * ```
 *
 * **3つの数をすべて音源の側で数える。** デバイスが鳴らしたフレーム
 * （`AudioOutput.framesPlayed`）は混ぜない。混ぜると2つ壊れる。
 *
 * - **数える時点がずれる。** `AudioPump.Step.EndOfSource` は音源を読み切った瞬間に
 *   返るが、デバイスはまだリングバッファ（`RING_MILLIS` = 500ms）を鳴らしている。
 *   **1 秒未満の音源が必ず異常になる**（2026-12-16 に 0.6 秒で再現）
 * - **単位がずれる。** `framesPlayed` はデバイスのレート、`totalFrames` は音源のレート。
 *   要求したレートで開けるとは限らない（`WasapiAudioOutput`）
 *
 * 判定そのものを [DesktopPlayer] から切り出してあるのは、
 * **`nutaudio.dll` に触らずに試験で縛るため**（docs/06 §6）。
 */
internal data class ReadTally(
    /** 音源から読めたフレーム数（`AudioPump.framesRead`）。 */
    val framesRead: Long,
    /** 音源が持つ総フレーム数。**分からない音源では 0**。 */
    val totalFrames: Long,
    /** 読み始めた音源フレーム。曲の頭からなら 0、シークしたならその行き先。 */
    val readOrigin: Long,
) {

    /** 読めるはずだったフレーム数。 */
    val expected: Long get() = totalFrames - readOrigin

    /**
     * 期待にまったく届いていないか。
     *
     * **[expected] が分からない（0 以下）なら異常と言わない。**
     * 長さの分からない音源を全部「読み取れなかった」と言うことになる。
     */
    fun isTooShort(ratio: Double = SHORT_RATIO): Boolean =
        expected > 0L && framesRead < expected * ratio

    /** 記録に出す百分率。[expected] が分からなければ 0。 */
    fun percent(): Long = if (expected > 0L) framesRead * 100L / expected else 0L

    override fun toString(): String = "$framesRead / $expected フレーム（${percent()}%）"

    companion object {

        /**
         * 「ほぼ鳴った」を異常と呼ばないための緩い閾値（docs/adr/0073 決定1）。
         *
         * **0.5 のまま据え置く**（docs/adr/0081 決定4）。実際に踏んだ壊れたキャッシュは
         * 1.7% だったので半分でも十分に捕まる。誤判定の原因は閾値ではなく、
         * **比べていた量**の方だった。
         */
        const val SHORT_RATIO = 0.5
    }
}
