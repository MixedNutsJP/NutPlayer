package com.mixednuts.nutplayer.desktop.ui.library

import com.mixednuts.nutplayer.domain.folder.FolderNode
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.Artist
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.Track

/**
 * ライブラリ画面の状態。
 *
 * `isLoading: Boolean` と `error: String?` を並べると「読み込み中かつエラー」という
 * 存在しない状態が表現できてしまうので `sealed` にする（docs/06 §1.5）。
 */
sealed interface LibraryUiState {

    data object Loading : LibraryUiState

    data class Ready(
        val artists: List<Artist>,
        /** 一覧を絞っているアーティスト。null なら全件（docs/adr/0047）。 */
        val selectedArtist: ArtistName?,
        val albums: List<Album>,
        /** 右のペインに出す。何も選ばれていなければ null。 */
        val selected: SelectedAlbum?,
        val folder: FolderBrowse,
    ) : LibraryUiState
}

/** 選択中のアルバムと、その収録曲。 */
data class SelectedAlbum(
    val id: AlbumId,
    val title: String,
    val tracks: List<Track>,
)

/**
 * いま開いているフォルダを、**ルートからの列**として表す（docs/adr/0047）。
 *
 * ```
 * すべて        ラブライブ      Aqours
 * ラブライブ ◀   μ's           01.flac
 * ゆず           Aqours   ◀     02.flac
 * ```
 *
 * **階層の深さは決め打てない。** 実測でほぼ3層だが、2層のものも4層のものもある。
 * 面の数を固定せず、潜った分だけ列を足す。
 *
 * ルートは空文字で表す。`FolderTree` がその約束で組まれている。
 */
data class FolderBrowse(
    val path: String,
    val columns: List<FolderColumn>,
) {
    val isRoot: Boolean get() = path.isEmpty()

    companion object {

        /** 一番左の列の見出し。 */
        const val ROOT_TITLE = "すべて"

        val Root: FolderBrowse = FolderBrowse(path = "", columns = emptyList())

        /**
         * [path] へ至る各段を列にする。
         *
         * [childrenOf] を関数で受けるのは、**木を組まずに検査できるようにする**ため。
         */
        fun of(path: String, childrenOf: (String) -> List<FolderNode>): FolderBrowse {
            val segments = path.split('/').filter { it.isNotEmpty() }

            // "" → "a" → "a/b" → …。列の元になるパス。
            val paths = listOf("") + segments.indices.map { segments.take(it + 1).joinToString("/") }

            val columns = paths.mapIndexed { index, columnPath ->
                FolderColumn(
                    path = columnPath,
                    title = if (columnPath.isEmpty()) ROOT_TITLE else columnPath.substringAfterLast('/'),
                    entries = childrenOf(columnPath),
                    selectedChildPath = paths.getOrNull(index + 1),
                )
            }

            // **開いた先が空なら列を足さない。** 空の列は場所を取るだけ。
            return FolderBrowse(
                path = path,
                columns = if (columns.size > 1 && columns.last().entries.isEmpty()) {
                    columns.dropLast(1)
                } else {
                    columns
                },
            )
        }
    }
}

/** 列1つ。1つのフォルダの直下を並べる。 */
data class FolderColumn(
    val path: String,
    val title: String,
    val entries: List<FolderNode>,
    /** この列で選ばれている子。**右隣の列の元**。 */
    val selectedChildPath: String?,
)

/**
 * 左のサイドバーで選ぶ軸。
 *
 * Android 版の `LibraryTab` とは**別に持つ**。あちらは4タブを横スワイプで巡る前提
 * （docs/adr/0032）で、デスクトップは常時表示のサイドバーになるため、
 * 取りうる値も並べ方も同じにならない。
 */
enum class LibraryAxis(val label: String) {
    ARTISTS("アーティスト"),
    ALBUMS("アルバム"),
    FOLDERS("フォルダ"),

    /**
     * ユーザーが作った並び（docs/adr/0055）。
     *
     * 他の3つは**サーバのライブラリの見方**だが、これだけは端末側のもの。
     * それでも軸に混ぜるのは、利用者から見れば「左で選んで右で聴く」が同じだから。
     */
    PLAYLISTS("プレイリスト"),
}

/**
 * サイドバーの下段に置く面（docs/adr/0051）。
 *
 * 一覧の軸（[LibraryAxis]）とは役割が違うので**同じ列挙に混ぜない**
 * （docs/adr/0046 決定2 と同じ考え方）。
 */
enum class ToolPane(val label: String) {
    EFFECT("EQ/VFX"),
    SETTINGS("設定"),
}
