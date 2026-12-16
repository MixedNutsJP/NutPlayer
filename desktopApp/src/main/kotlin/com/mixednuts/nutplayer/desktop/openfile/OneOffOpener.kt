package com.mixednuts.nutplayer.desktop.openfile

import java.nio.file.Path

/**
 * 外から開かれた1曲を、**整える**と**鳴らす**に分けて受ける口（docs/adr/0084 決定3）。
 *
 * 1つの `open(path)` にまとめていた頃は、`controller().play()` まで済ませてから
 * 呼び出し側が画面を切り替えており、**「起動しています…」のまま音が出ていた。**
 *
 * ```
 * 1. 窓の1枚目を描き終える    （呼び出し側）
 * 2. prepare(path)            まだ音は出ない
 * 3. 画面を単発の面へ送る      （呼び出し側）
 * 4. start()                  ここで鳴る
 * ```
 *
 * **[RootPresenter] が [OpenFilePlayer] を直に持たないための抽象**でもある
 * （docs/06-coding-standards.md §2.2）。
 */
interface OneOffOpener {

    /**
     * 鳴らす直前まで整える。**音は出ない。**
     *
     * @return 整ったら true。false のときは理由が `notice` に入っている
     */
    suspend fun prepare(path: Path): Boolean

    /** 整えた単発を鳴らし始める。**[prepare] が true を返した後にだけ呼ぶ。** */
    fun start()
}
