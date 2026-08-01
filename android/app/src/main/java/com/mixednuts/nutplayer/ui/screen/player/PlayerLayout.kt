package com.mixednuts.nutplayer.ui.screen.player

/**
 * プレイヤー画面の配置（docs/adr/0020）。
 *
 * **幅ではなく高さで切り替える。** Flip6 のカバー画面は 352dp 幅で、
 * メイン画面の 360dp とほぼ同じ。足りないのは高さだけで、
 * 幅で分岐すると Fold6 のカバー（352 × 864dp）まで巻き込んでしまう。
 *
 * `WindowSizeClass` を使わないのは、**Composable を描画しないとテストできない**ため。
 * 本リポジトリに `androidTest` は無く、Compose UI テストも書かない方針
 * （docs/06-coding-standards.md §5.5）。判定を純粋関数にしておけば境界を JVM で固定できる。
 */
enum class PlayerLayout {

    /** 縦積み。ジャケットを大きく出す。 */
    TALL,

    /** 横並び。ジャケットを左、曲情報を右に置いて約 100dp 節約する。 */
    SHORT,
    ;

    companion object {

        /**
         * この高さ未満を [SHORT] とする。Material の compact height の境界。
         *
         * ```
         * Flip6 カバー   339dp  → SHORT
         * Fold6 カバー   864dp  → TALL
         * Flip6 メイン   880dp  → TALL
         * ```
         */
        const val SHORT_MAX_HEIGHT_DP: Int = 480

        /**
         * 描画領域の高さから配置を決める。
         *
         * [heightDp] は OS 由来の値なので、0 や負値が来ても例外を投げない。
         * その場合は狭い側（[SHORT]）に倒す。**操作が届かないより、詰めて出す方が安全**。
         */
        fun of(heightDp: Int): PlayerLayout =
            if (heightDp < SHORT_MAX_HEIGHT_DP) SHORT else TALL
    }
}
