package com.mixednuts.nutplayer.domain.library

import kotlinx.coroutines.flow.Flow

/**
 * ライブラリの出所を読み、選び、反映する（docs/adr/0076 決定7）。
 *
 * **「選ぶ」には保存だけでなく副作用が付く。**
 *
 * | | |
 * |---|---|
 * | 保存 | 次回起動でも同じ出所で開く |
 * | 読み取りの許可 | Android は SAF の許可を永続化しないと次回読めない（決定1） |
 * | 差し替え | ライブラリと再生の宛先を入れ替える（決定5・6） |
 *
 * **この3つを1つの口にまとめる。** 呼ぶ側（`RootViewModel`）が
 * 順番を間違える余地を作らない。許可を取る前に保存すると、
 * **次回起動で「選んだのに読めない」状態になる。**
 *
 * ## 契約だけを domain に置く
 *
 * 実体は `androidApp` 側（`AndroidLibrarySourceGateway`）。
 * `SessionStore` や `DocumentGateway` と同じ形で、
 * **`shared` は Android を一切 import しない**（docs/adr/0037）。
 *
 * Windows は `LibrarySourceSwitch` が同じ役目を直に担っており、
 * **この口は通らない**（Hilt が無いので組み立てで繋げば足りる）。
 */
interface LibrarySourceGateway {

    /** いまの出所。**まだ選んでいなければ null**（docs/adr/0070 決定5）。 */
    fun observe(): Flow<LibrarySource?>

    /** いまの出所を1度だけ読む。 */
    suspend fun read(): LibrarySource?

    /**
     * 選ぶ。**保存・許可・差し替えをこの順で行うこと。**
     *
     * 失敗しても投げない。許可が取れなければ走査が空になるだけで、
     * そのとき画面に出る。ここで落とすと**何も選べなくなる。**
     */
    suspend fun choose(source: LibrarySource)

    /**
     * 保存済みの出所を**いまのアプリへ反映する**（起動時に呼ぶ）。
     *
     * [choose] と違い、保存も許可の取得もしない。
     */
    suspend fun apply(source: LibrarySource)
}
