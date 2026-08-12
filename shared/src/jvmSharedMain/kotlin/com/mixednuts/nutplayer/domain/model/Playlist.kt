package com.mixednuts.nutplayer.domain.model

/**
 * ユーザーが作ったプレイリスト。**端末ローカルにのみ存在する**（docs/adr/0015）。
 *
 * サーバに複製が無いため、端末を初期化すると消える。
 * 退避手段は M3U のエクスポートだけなので、あれは必須機能として扱う。
 */
data class Playlist(
    val id: PlaylistId,
    val name: String,
    val entries: List<PlaylistEntry>,
) {
    val trackCount: Int get() = entries.size

    /** キューに載せられる曲だけ。ライブラリに居ない曲は飛ばす。 */
    val playableTracks: List<Track> get() = entries.mapNotNull { it.track }

    /** ライブラリで解決できなかった曲の数。0 より大きければ画面で知らせる。 */
    val missingCount: Int get() = entries.count { !it.isPlayable }
}

/**
 * プレイリストの1行。
 *
 * [track] が null になるのは、キャッシュ DB を捨てた直後や
 * サーバから曲が消えた場合。**行は消さず [titleSnapshot] で描く**（docs/adr/0016）。
 * 黙って減るより、減ったことが見えるほうがよい。
 */
data class PlaylistEntry(
    val position: Int,
    val trackId: TrackId,
    val titleSnapshot: String,
    val track: Track?,
) {
    val displayTitle: String get() = track?.title ?: titleSnapshot

    val isPlayable: Boolean get() = track != null
}

/**
 * 一覧用の軽い表現。曲の実体を解決しない。
 *
 * [Playlist] を一覧にも使うと、45件のプレイリストを描くために全曲を
 * キャッシュ DB から引くことになる。一覧に要るのは名前と件数だけなので分ける。
 */
data class PlaylistSummary(
    val id: PlaylistId,
    val name: String,
    val trackCount: Int,
)
