package com.mixednuts.nutplayer.domain.model

/**
 * ジャケットの要求サイズ。
 *
 * サーバは `128` / `512` / `original` の3値しか受け付けず、
 * それ以外は 422 を返す（docs/04-api-design.md §5）。
 * Int で持つと不正な値がコンパイルを通ってしまうため列挙で表す。
 */
enum class CoverSize(val parameter: String) {
    /** 一覧・ミニプレーヤー向け。 */
    THUMBNAIL("128"),

    /** 詳細・再生画面向けの既定値。 */
    FULL("512"),

    /** 無変換。帯域を使うため既定にはしない。 */
    ORIGINAL("original"),
}
