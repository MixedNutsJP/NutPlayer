package com.mixednuts.nutplayer.domain.model

/**
 * ID を生の [Long] / [String] で持つと引数の取り違えがコンパイルを通ってしまうため、
 * value class で型を付ける。実行時のオーバーヘッドは無い。
 */
@JvmInline
value class TrackId(val value: Long)

/**
 * サーバが内容から決定する安定 ID（md5(album_artist + album) の先頭16桁など）。
 * 連番ではないため、再スキャンでも変化しない。
 */
@JvmInline
value class AlbumId(val value: String)

/**
 * ALBUMARTIST タグの値。楽曲ごとの実演者 (Track.artist) とは別物で、
 * 一覧の集約キーはこちら。詳細は docs/adr/0003 を参照。
 */
@JvmInline
value class ArtistName(val value: String)
