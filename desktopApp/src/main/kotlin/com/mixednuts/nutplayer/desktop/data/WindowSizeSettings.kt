package com.mixednuts.nutplayer.desktop.data

/**
 * 窓の大きさ（docs/adr/0065 決定2）。
 *
 * キューの面は**窓の中で場所を分ける**ので、一覧が狭ければ利用者が窓を広げる。
 * 覚えておかないと**起動のたびに同じ調整をやり直す**ことになる。
 *
 * `DpSize` ではなく数で持つのは、**保存する形がここで決まる**ため。
 * `Dp` は画面の型で、設定ファイルには入らない。
 *
 * 位置は持たない。**画面の構成が変わったとき、窓が見えない場所へ出る**（決定3）。
 */
data class WindowSizeSettings(
    val widthDp: Float,
    val heightDp: Float,
) {

    /**
     * 画面へ収まる大きさに直す（docs/adr/0065 決定5）。
     *
     * 外付けで広げたまま外した、解像度を変えた、設定ファイルを手で書き換えた ――
     * **どれでも窓が画面の外へ出る。** 読むときに必ず通す。
     *
     * 画面が極端に狭いときは最小の方を優先する。**窓が潰れて何も出せないよりはみ出す方がまし。**
     */
    fun fittedInto(availableWidthDp: Float, availableHeightDp: Float): WindowSizeSettings =
        WindowSizeSettings(
            widthDp = widthDp.coerceIn(MINIMUM_WIDTH_DP, maxOf(availableWidthDp, MINIMUM_WIDTH_DP)),
            heightDp = heightDp.coerceIn(MINIMUM_HEIGHT_DP, maxOf(availableHeightDp, MINIMUM_HEIGHT_DP)),
        )

    companion object {

        /** サイドバーと3面が並ぶ幅（docs/adr/0047 の列は最低 280dp）。 */
        const val DEFAULT_WIDTH_DP: Float = 1280f

        const val DEFAULT_HEIGHT_DP: Float = 760f

        /** これを割ると面が1つも並ばない。 */
        const val MINIMUM_WIDTH_DP: Float = 900f

        /** これを割ると再生バーも出せない。 */
        const val MINIMUM_HEIGHT_DP: Float = 400f

        val Default: WindowSizeSettings =
            WindowSizeSettings(widthDp = DEFAULT_WIDTH_DP, heightDp = DEFAULT_HEIGHT_DP)
    }
}
