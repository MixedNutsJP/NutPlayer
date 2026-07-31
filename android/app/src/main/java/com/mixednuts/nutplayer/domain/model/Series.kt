package com.mixednuts.nutplayer.domain.model

/**
 * 第1階層フォルダで束ねた単位。フランチャイズ横断の閲覧に使う（docs/adr/0011）。
 *
 * 実測では 45 シリーズ中 38 が単一アーティストで、複数を含むのは
 * ラブライブ・ボカロ系・THE IDOLM@STER など7つだけ。
 */
data class Series(
    val name: SeriesName,
    val albumCount: Int,
    val trackCount: Int,
    val artistCount: Int,
    /** 代表アーティスト。[artistCount] が 1 のときだけ「唯一のアーティスト」を意味する。 */
    val representativeArtist: ArtistName,
) {
    /**
     * 配下が1組だけならその名前。複数なら null。
     *
     * 「1組かどうか」の判定をここに一本化することで、一覧の副題の出し分けと
     * シリーズ詳細のチップ行の有無が同じ規則から決まる。
     */
    val soleArtist: ArtistName?
        get() = representativeArtist.takeIf { artistCount == 1 }
}
