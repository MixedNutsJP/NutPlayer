package com.mixednuts.nutplayer.desktop.ui.root

import com.mixednuts.nutplayer.domain.library.LibrarySource

/**
 * 出所を切り替える口（docs/adr/0070 決定5）。
 *
 * **設定の面に [RootPresenter] をまるごと渡さない**（[SessionEnder] と同じ理由）。
 * あちらは起動時の判断と取り込みの進行を持っていて、
 * 設定の面がそこへ触れる理由が無い。
 *
 * ## ログアウトとは違う
 *
 * 出所を変えても**トークンは捨てない。** 捨てると、オンラインへ戻るたびに
 * 入り直すことになる。止めるのは再生だけ。
 *
 * 返った時点で一覧は新しい出所のものに差し替わっている。
 * **呼んだ側が画面を切り替えない**のは、どの経路で切り替えても
 * 行き先が1つになるようにするため（[SessionEnder] と同じ）。
 */
interface SourceSwitcher {

    /**
     * 出所を変える。
     *
     * **再生を止め、曲目を捨ててから移る。** 別の入れ物の曲がキューに
     * 残っていると、押した瞬間に開けない曲を引く。
     */
    fun switchSource(source: LibrarySource)
}
