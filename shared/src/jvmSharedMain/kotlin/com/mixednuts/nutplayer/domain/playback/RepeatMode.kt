package com.mixednuts.nutplayer.domain.playback

/**
 * リピートの段。
 *
 * Media3 は `Player.REPEAT_MODE_OFF` などの Int 定数で持つが、
 * domain は Android に依存しないため独自の列挙にする（docs/06-coding-standards.md §2.4）。
 * Media3 の定数への写像は playback 層の `PlaybackModeMapper` が担う。
 */
enum class RepeatMode {
    /** キュー終端で停止する。 */
    OFF,

    /** キュー終端から先頭へ戻る。 */
    ALL,

    /** 同じ曲を繰り返す。 */
    ONE,
}
