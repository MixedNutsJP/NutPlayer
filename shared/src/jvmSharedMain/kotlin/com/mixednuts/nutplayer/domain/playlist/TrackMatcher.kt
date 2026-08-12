package com.mixednuts.nutplayer.domain.playlist

import com.mixednuts.nutplayer.domain.model.Track
import javax.inject.Inject

/**
 * M3U の1行をライブラリの曲へ突き合わせる（docs/08-playlist-and-m3u.md §4）。
 *
 * **Android に依存しない**ので、5段の優先順位を端末なしでテストできる。
 *
 * 索引はライブラリ全曲（2,035 件）から1度だけ組む。行ごとに全件を舐めると
 * 100 行の M3U で 20 万回の比較になる。
 */
class TrackMatcher @Inject constructor() {

    /** [library] は照合対象の全曲。呼び出しごとに索引を組み直す。 */
    fun index(library: List<Track>): Index = Index(library)

    class Index(library: List<Track>) {

        private val byTrackId: Map<Long, Track> = library.associateBy { it.id.value }

        private val byPath: Map<String, Track> =
            library.mapNotNull { track -> track.relativePath?.let { it to track } }.toMap()

        private val byAlbumAndTitle: Map<Pair<String, String>, Track> =
            library.associateBy { it.albumId.value to MatchKey.ofTitle(it.title) }

        private val byFolderAndFile: Map<Pair<String, String>, Track> =
            library.mapNotNull { track ->
                track.relativePath?.let { path ->
                    (MatchKey.parentFolderOf(path) to MatchKey.ofFileName(
                        MatchKey.fileNameOf(path),
                    )) to track
                }
            }.toMap()

        /**
         * 曲名が**ライブラリ全体で一意**なものだけ。
         * 重複する曲名は入れない。同名異曲を取り違えるくらいなら未解決にする。
         */
        private val byUniqueTitle: Map<String, Track> =
            library.groupBy { MatchKey.ofTitle(it.title) }
                .filterValues { it.size == 1 }
                .mapValues { (_, tracks) -> tracks.first() }

        /**
         * 上から順に試し、最初に当たったものを採る。
         *
         * @param titleHint `#EXTINF` の表示名。`artist - title` の形が慣習。
         */
        fun resolve(
            uri: String,
            trackId: Long?,
            albumId: String?,
            titleHint: String?,
        ): ResolvedEntry? =
            byId(trackId, uri, titleHint)
                ?: byAlbum(albumId, uri, titleHint)
                ?: byExactPath(uri)
                ?: byFolderFile(uri)
                ?: byUniqueTitleOf(uri, titleHint)

        /**
         * 段1。**`id` だけを信じない。**
         *
         * 曲名も照合しないと、サーバの再取り込みで `id` が振り直されたときに
         * **「別の曲が入っている」という最悪の壊れ方**をする。
         * 食い違ったら段2へ落とす。
         */
        private fun byId(trackId: Long?, uri: String, titleHint: String?): ResolvedEntry? {
            val track = trackId?.let { byTrackId[it] } ?: return null
            val expected = titleCandidates(uri, titleHint)
            // 曲名の手掛かりが1つも無ければ id を信じるしかない。
            if (expected.isEmpty()) return ResolvedEntry(track, MatchSource.TrackId)
            val actual = MatchKey.ofTitle(track.title)
            return if (actual in expected) ResolvedEntry(track, MatchSource.TrackId) else null
        }

        /** 段2。`id` が変わっても `album_id` は内容から決まるので生き残る。 */
        private fun byAlbum(albumId: String?, uri: String, titleHint: String?): ResolvedEntry? {
            if (albumId == null) return null
            return titleCandidates(uri, titleHint)
                .firstNotNullOfOrNull { byAlbumAndTitle[albumId to it] }
                ?.let { ResolvedEntry(it, MatchSource.AlbumIdAndTitle) }
        }

        /** 段3。`rel_path` の完全一致。本アプリが書いた M3U と、同じ構成の他アプリ。 */
        private fun byExactPath(uri: String): ResolvedEntry? =
            byPath[uri]?.let { ResolvedEntry(it, MatchSource.ExactPath) }

        /**
         * 段4。親フォルダ + ファイル名。外部の M3U 向け。
         *
         * ファイル名だけでは弱すぎる（`Interlude.flac` は複数アルバムにある）。
         */
        private fun byFolderFile(uri: String): ResolvedEntry? {
            val fileName = MatchKey.fileNameOf(uri)
            if (fileName.isEmpty()) return null
            val key = MatchKey.parentFolderOf(uri) to MatchKey.ofFileName(fileName)
            return byFolderAndFile[key]?.let { ResolvedEntry(it, MatchSource.FolderAndFileName) }
        }

        /** 段5。曲名が一意なときだけ。コンピに移った曲などの最後の手段。 */
        private fun byUniqueTitleOf(uri: String, titleHint: String?): ResolvedEntry? =
            titleCandidates(uri, titleHint)
                .firstNotNullOfOrNull { byUniqueTitle[it] }
                ?.let { ResolvedEntry(it, MatchSource.UniqueTitle) }

        /**
         * 曲名の候補。手掛かりが複数の形で来るので、あり得るものを並べて順に試す。
         *
         * - `#EXTINF` の `artist - title` から後半
         * - `#EXTINF` 全体（`-` を含まない場合）
         * - URI のファイル名
         */
        private fun titleCandidates(uri: String, titleHint: String?): List<String> {
            val fromHint = titleHint?.let { hint ->
                val separator = hint.lastIndexOf(ARTIST_TITLE_SEPARATOR)
                if (separator >= 0) {
                    listOf(
                        MatchKey.ofTitle(hint.substring(separator + ARTIST_TITLE_SEPARATOR.length)),
                        MatchKey.ofTitle(hint),
                    )
                } else {
                    listOf(MatchKey.ofTitle(hint))
                }
            }.orEmpty()

            val fromUri = MatchKey.fileNameOf(uri)
                .takeIf { it.isNotEmpty() }
                ?.let { listOf(MatchKey.ofFileName(it)) }
                .orEmpty()

            return (fromHint + fromUri).filter { it.isNotEmpty() }.distinct()
        }
    }

    private companion object {
        /** `artist - title`。M3U の慣習。 */
        const val ARTIST_TITLE_SEPARATOR = " - "
    }
}
