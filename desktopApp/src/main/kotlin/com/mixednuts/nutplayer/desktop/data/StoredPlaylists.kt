package com.mixednuts.nutplayer.desktop.data

import kotlinx.serialization.Serializable

/**
 * プレイリストの保存形（docs/adr/0055）。
 *
 * **domain の型をそのまま直列化しない**（[StoredEffects] と同じ考え方）。
 * `Playlist` は解決済みの `Track` を抱えているが、あれはライブラリ側の
 * キャッシュから作る派生物で、保存すべきものではない。
 * 保存するのは**曲の id と、追加した時点の曲名**だけ（docs/08 §1.3）。
 *
 * ## Room 相当の性質をどう保つか
 *
 * Android は Room で、キャッシュとは別の DB に置いている（docs/adr/0016）。
 * Windows にはキャッシュ DB そのものが無い（ライブラリは起動ごとに同期する）ので、
 * **持つべき性質だけを移す。**
 *
 * | Room の性質 | ここでの実現 |
 * |---|---|
 * | キャッシュを捨てても残る | 別ファイル（`playlists.json`）に置く |
 * | スキーマ変更で消えない | [version] を持ち、読めない版は**捨てずに退避** |
 * | 書き込みが中断しても壊れない | [DesktopStorage] の tmp + move（原子的） |
 * | 順序が 0..n-1 で隙間なし | 読み書きのたびに振り直す |
 *
 * **読み込みは何が入っていても落ちない。** 手で書き換えられても、
 * アプリが起動しなくなるのは割に合わない。
 */
@Serializable
data class StoredPlaylists(
    /**
     * 保存形の版。**上げるのは読み方を変えたときだけ。**
     *
     * 中身を足すだけなら上げない（既定値付きで読めるため）。
     */
    val version: Int = CURRENT_VERSION,
    val playlists: List<StoredPlaylist> = emptyList(),
) {
    companion object {

        const val CURRENT_VERSION = 1

        val Empty: StoredPlaylists = StoredPlaylists()
    }
}

@Serializable
data class StoredPlaylist(
    val id: Long,
    val name: String,
    val entries: List<StoredEntry> = emptyList(),
)

/**
 * プレイリストの1行。
 *
 * [titleSnapshot] を持つのは、曲がライブラリから消えても
 * **行を消さずに描く**ため（docs/08 §1.3）。黙って減るより見えるほうがよい。
 */
@Serializable
data class StoredEntry(
    val trackId: Long,
    val titleSnapshot: String,
)
