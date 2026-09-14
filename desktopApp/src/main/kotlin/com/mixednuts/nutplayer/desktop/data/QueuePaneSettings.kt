package com.mixednuts.nutplayer.desktop.data

/**
 * キューの面の出し方（docs/adr/0062 決定2）。
 *
 * 開閉と高さを**組で持つ。** 別々に覚えると「開いているが高さが 0」のような
 * 組み合わせが表現できてしまう。
 *
 * 高さを `Dp` ではなく数で持つのは、**保存する形がここで決まる**ため。
 * `Dp` は画面の型で、設定ファイルには入らない。
 */
data class QueuePaneSettings(
    val isOpen: Boolean,
    val heightDp: Float,
) {

    companion object {

        /** 掴める幅。区切り線（1dp）では細すぎて掴めない。 */
        const val SPLITTER_HEIGHT_DP: Float = 6f


        /** 曲が4〜5行と、まとまりの見出しが見える高さ。 */
        const val DEFAULT_HEIGHT_DP: Float = 240f

        /** これを割るとジャケットも曲名も出せない。 */
        const val MINIMUM_HEIGHT_DP: Float = 150f

        /** 一覧の側が潰れない上限。 */
        const val MAXIMUM_HEIGHT_DP: Float = 560f
    }
}
