package com.mixednuts.nutplayer.domain.tag

/**
 * 音源ファイルからタグを読む（docs/adr/0070 決定6）。
 *
 * **形式ごとに1つ実装する。** 形式を増やすときは読み手を1つ足すだけで、
 * 既存の読み手も走査側も触らない。
 *
 * ## なぜ自前で書くか
 *
 * 1. ライセンスの義務が増えない（配布物を公開する）
 * 2. **`shared` に置けて Android 版でもそのまま使える。**
 *    `MediaMetadataRetriever` は Android 専用で `shared` に置けない（docs/adr/0037）
 * 3. **文字コードの乱れを自分で扱える**（[TagText]。docs/adr/0070 決定7）
 *
 * ## 投げないこと
 *
 * **読めなければ null を返す。** 1曲読めないのは通常運転の範囲
 * （壊れたファイル・途中で切れたファイル・中身が形式と違う）で、
 * 走査側は次のファイルへ進めばよい。
 * 例外にすると、1曲のせいでライブラリ全体が出なくなる。
 */
interface TagReader {

    /** この読み手が扱う拡張子（小文字・ドット無し）。 */
    val extensions: Set<String>

    /**
     * 読む。**読めなければ null。投げない。**
     *
     * 受けるのは [AudioFileRef]（docs/adr/0076 決定2）。
     * **パスではない** — Android ではパスで開けないため。
     */
    fun read(file: AudioFileRef): TrackTags?
}
