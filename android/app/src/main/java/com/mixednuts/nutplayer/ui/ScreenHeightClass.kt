package com.mixednuts.nutplayer.ui

/**
 * 描画領域の高さの区分（docs/adr/0020）。
 *
 * **幅ではなく高さで切り替える。** Flip6 のカバー画面は 352dp 幅で、
 * メイン画面の 360dp とほぼ同じ。足りないのは高さだけで、
 * 幅で分岐すると Fold6 のカバー（352 × 864dp）まで巻き込んでしまう。
 *
 * `WindowSizeClass` を使わないのは、**Composable を描画しないとテストできない**ため。
 * 本リポジトリに `androidTest` は無く、Compose UI テストも書かない方針
 * （docs/06-coding-standards.md §5.5）。判定を純粋関数にしておけば境界を JVM で固定できる。
 *
 * 画面ごとに別々の閾値を持たせない。**同じ端末で画面によって扱いが変わると、
 * どこが「低い画面向け」なのかを画面ごとに覚えることになる。**
 */
enum class ScreenHeightClass {

    /** 通常。既存の配置をそのまま使う。 */
    REGULAR,

    /** 低い。ジャケットを小さくし、縦に積むものを減らす。 */
    COMPACT,
    ;

    companion object {

        /**
         * この高さ未満を [COMPACT] とする。Material の compact height の境界。
         *
         * ```
         * Flip6 カバー   339dp  → COMPACT
         * Fold6 カバー   864dp  → REGULAR
         * Flip6 メイン   880dp  → REGULAR
         * ```
         */
        const val COMPACT_MAX_HEIGHT_DP: Int = 480

        /**
         * 描画領域の高さから区分を決める。
         *
         * [heightDp] は OS 由来の値なので、0 や負値が来ても例外を投げない。
         * その場合は狭い側（[COMPACT]）に倒す。**操作が届かないより、詰めて出す方が安全**。
         */
        fun of(heightDp: Int): ScreenHeightClass =
            if (heightDp < COMPACT_MAX_HEIGHT_DP) COMPACT else REGULAR
    }
}
