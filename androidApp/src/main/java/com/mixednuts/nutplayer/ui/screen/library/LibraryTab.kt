package com.mixednuts.nutplayer.ui.screen.library

/**
 * ライブラリのタブ。
 *
 * ラベルを enum に持たせているのは、`TabRow(selectedTabIndex = tab.ordinal)` で
 * **宣言順がそのまま表示順になる**ため。表示順とラベルを同じ場所に置く方が壊れにくく、
 * タブを増やすときはコンストラクタ引数が必須なのでコンパイラが漏れを検出する。
 */
enum class LibraryTab(val label: String) {
    ARTISTS("アーティスト"),
    ALBUMS("アルバム"),
    FOLDERS("フォルダ"),
    PLAYLISTS("プレイリスト"),
}
