package com.mixednuts.nutplayer.domain.playback

/**
 * シャッフルとリピートの組（docs/adr/0019）。
 *
 * Media3 は `shuffleModeEnabled: Boolean` と `repeatMode: Int` を独立に持つが、
 * こちらは**実在する6組をすべて名前で持つ**。1つのボタンをタップごとに巡回させるため、
 * 「次はどれか」を書ける場所が要る。
 *
 * **6値なのは [of] を全域関数にするため。** 巡回に現れない [SHUFFLE_REPEAT_ONE] は、
 * 通知・Bluetooth・Android Auto から変更されたときに実際に届く。
 * 5値にすると受け取ったときに「近い方へ寄せる」処理が要り、
 * 外から来た状態を黙って別の状態に読み替えることになる。
 */
enum class PlaybackMode(
    /** 画面に出す名前。表示文言と状態を同じ場所に置くと、値を足したときの漏れが出ない。 */
    val label: String,
    val shuffleEnabled: Boolean,
    val repeat: RepeatMode,
) {
    SEQUENTIAL("順再生", shuffleEnabled = false, repeat = RepeatMode.OFF),
    REPEAT_ALL("全曲リピート", shuffleEnabled = false, repeat = RepeatMode.ALL),
    REPEAT_ONE("1曲リピート", shuffleEnabled = false, repeat = RepeatMode.ONE),
    SHUFFLE("シャッフル", shuffleEnabled = true, repeat = RepeatMode.OFF),
    SHUFFLE_REPEAT_ALL("シャッフル + 全曲リピート", shuffleEnabled = true, repeat = RepeatMode.ALL),

    /** 巡回には現れない。外部から変更されたときだけ到達する。 */
    SHUFFLE_REPEAT_ONE("シャッフル + 1曲リピート", shuffleEnabled = true, repeat = RepeatMode.ONE),
    ;

    /**
     * ボタンをタップしたときの次のモード。巡回は5状態で、6番目は含まない。
     *
     * **`entries[(ordinal + 1) % size]` で書かない。** 宣言順をどう並べ替えても
     * 6番目が巡回に入ってしまう。`when` なら網羅性検査が働き、値を足したときに
     * コンパイラが漏れを検出する。
     */
    fun next(): PlaybackMode = when (this) {
        SEQUENTIAL -> REPEAT_ALL
        REPEAT_ALL -> REPEAT_ONE
        REPEAT_ONE -> SHUFFLE
        SHUFFLE -> SHUFFLE_REPEAT_ALL
        SHUFFLE_REPEAT_ALL -> SEQUENTIAL
        // 外部から入り込んだときの出口。
        SHUFFLE_REPEAT_ONE -> SEQUENTIAL
    }

    /** リピートの段は保ったままシャッフルだけを切り替える。「シャッフル再生」で使う。 */
    fun withShuffle(enabled: Boolean): PlaybackMode = of(enabled, repeat)

    companion object {
        /** 既定。順再生でリピートなし。 */
        val Default: PlaybackMode = SEQUENTIAL

        /**
         * player から読んだ実値を写す。6組すべてが値として在るので**全域**。
         * 読み替えも既定値へのフォールバックも要らない。
         */
        fun of(shuffleEnabled: Boolean, repeat: RepeatMode): PlaybackMode =
            entries.first { it.shuffleEnabled == shuffleEnabled && it.repeat == repeat }

        /**
         * 保存名から復元する。序数ではなく名前で保存しているのは、
         * 宣言順を変えたときに黙って別のモードにならないようにするため。
         * 未知の名前（新しい版が保存した値）は [Default] に落とす。
         */
        fun ofNameOrDefault(name: String?): PlaybackMode =
            entries.firstOrNull { it.name == name } ?: Default
    }
}
