package com.mixednuts.nutplayer.ui.screen.library

/**
 * フォルダ一覧のスクロール位置。
 *
 * **フォルダタブだけがこれを必要とする。** 他のタブは画面遷移なので、
 * Navigation が戻ったときに `rememberSaveable` を復元してくれる。
 * フォルダは**同じ画面で中身だけ入れ替わる**ため、自分で覚えるしかない。
 *
 * `LazyListState` をそのまま持ち回さないのは、あれが Compose の実行時に
 * 束ねられた状態で、ViewModel に置くとライフサイクルが噛み合わないため。
 * **復元に足るのはこの2つの数値だけ。**
 */
data class FolderScroll(
    val index: Int,
    val offset: Int,
)
