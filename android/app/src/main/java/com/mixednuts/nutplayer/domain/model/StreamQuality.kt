package com.mixednuts.nutplayer.domain.model

/**
 * ストリームの音質。サーバの `?quality=` に渡す3値
 * （docs/04-api-design.md §6、docs/adr/0025）。
 *
 * サーバは未対応値を 400 で弾くため、[CoverSize] と同じく列挙で表す。
 * String で持つと綴り間違いがコンパイルを通ってしまう。
 *
 * **[parameter] からコーデックを決め打ちしてはいけない。** variant 未生成の曲や
 * 原本が mp3 の曲では、[MIDDLE] を要求しても原音が返る（サーバ側フォールバック）。
 * 再生側は Content-Type と中身に任せる。
 */
enum class StreamQuality(
    val parameter: String,
    /** 画面に出す名前。表示文言と値を同じ場所に置くと、値を足したときの漏れが出ない。 */
    val label: String,
    /** 1曲あたりの目安データ量。選ぶ材料になるので画面に出す。 */
    val dataUsage: String,
) {
    /** 無変換。既定。 */
    ORIGIN("origin", "原音", "1曲 30〜160MB"),

    /** mp3 320kbps。 */
    MIDDLE("middle", "標準", "1曲 10〜12MB"),

    /** mp3 256kbps。 */
    LOW("low", "軽量", "1曲 8〜10MB"),

    ;

    companion object {
        /**
         * 保存名から復元する。序数ではなく名前で保存しているのは、
         * 宣言順を変えたときに黙って別の音質にならないようにするため
         * （`PlaybackMode.ofNameOrDefault` と同じ考え方）。
         *
         * 既定値は接続種別で違う（[StreamQualityPreference]）ので、
         * 単一の Default は持たずに呼び出し側から受け取る。
         */
        fun ofNameOr(name: String?, fallback: StreamQuality): StreamQuality =
            entries.firstOrNull { it.name == name } ?: fallback
    }
}
