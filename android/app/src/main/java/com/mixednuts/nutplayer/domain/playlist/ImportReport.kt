package com.mixednuts.nutplayer.domain.playlist

import com.mixednuts.nutplayer.domain.model.Track

/**
 * 照合がどの段で当たったか（docs/08-playlist-and-m3u.md §4）。
 *
 * sealed にしてあるので、段を増やすと報告側の `when` が漏れを指摘する。
 */
sealed interface MatchSource {
    /** 本アプリが書いた M3U。通常はここで終わる。 */
    data object TrackId : MatchSource

    /** サーバの再取り込みで `id` が振り直された場合。 */
    data object AlbumIdAndTitle : MatchSource

    /** `rel_path` の完全一致。 */
    data object ExactPath : MatchSource

    /** 外部の M3U。親フォルダ + ファイル名。 */
    data object FolderAndFileName : MatchSource

    /** 曲がコンピに移った場合などの最後の手段。**一意のときだけ**採る。 */
    data object UniqueTitle : MatchSource
}

data class ResolvedEntry(
    val track: Track,
    val source: MatchSource,
)

/** 解決できなかった行。**元の情報を残して報告に出す。** */
data class UnresolvedEntry(
    val uri: String,
    val displayName: String?,
) {
    /** 画面に出す名前。`#EXTINF` があればそれ、無ければファイル名。 */
    val label: String get() = displayName ?: MatchKey.fileNameOf(uri).ifBlank { uri }
}

/**
 * インポートの結果。
 *
 * **未解決を黙って捨てない。** 別プロジェクトで、照合の取りこぼしに気づかず
 * 「欠落」と誤判定したことがある。見えていれば人間が判断できる（docs/08 §6）。
 */
data class ImportReport(
    val playlistName: String,
    val resolved: List<ResolvedEntry>,
    val unresolved: List<UnresolvedEntry>,
) {
    val addedCount: Int get() = resolved.size
    val missingCount: Int get() = unresolved.size
    val totalCount: Int get() = addedCount + missingCount

    val tracks: List<Track> get() = resolved.map { it.track }
}
