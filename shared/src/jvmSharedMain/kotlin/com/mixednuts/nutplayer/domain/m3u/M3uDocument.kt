package com.mixednuts.nutplayer.domain.m3u

/**
 * 解析した M3U。**Android に依存しない**（docs/03 §1）。
 *
 * 書式の詳細は docs/08-playlist-and-m3u.md §2。
 */
data class M3uDocument(
    val entries: List<M3uEntry>,
)

/**
 * M3U の1曲ぶん。
 *
 * [uri] だけが必須で、他は無いことがある。
 * 他アプリが書いた M3U は `#EXTINF` すら持たないことがあるため。
 */
data class M3uEntry(
    /** URI 行そのもの。相対パスのことも `https://…` のこともある。 */
    val uri: String,
    /** `#EXTINF` の秒数。無ければ null。 */
    val durationSeconds: Int? = null,
    /** `#EXTINF` の表示名（`artist - title` の形が慣習）。 */
    val displayName: String? = null,
    /** `#NUTPLAYER:` から読んだ手掛かり。他アプリの M3U では null。 */
    val hint: NutPlayerHint = NutPlayerHint.None,
)

/**
 * 本アプリが書き足す手掛かり（docs/adr/0017）。
 *
 * **`albumId` を併記するのが要点。** `trackId` は連番でサーバの再取り込みにより
 * 振り直され得るが、`albumId` は内容から決まるので生き残る。
 */
sealed interface NutPlayerHint {
    /** 他アプリが書いた M3U。パスから照合するしかない。 */
    data object None : NutPlayerHint

    data class Known(
        val trackId: Long?,
        val albumId: String?,
    ) : NutPlayerHint
}
