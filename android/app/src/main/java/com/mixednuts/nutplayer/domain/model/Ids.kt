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

/**
 * 第1階層フォルダ名。「ラブライブ」「THE IDOLM@STER」等のフランチャイズ軸。
 *
 * 一覧のキー・絞り込み引数・画面遷移の引数として [ArtistName] と同格に扱うため
 * 型を付ける（docs/adr/0011）。
 */
@JvmInline
value class SeriesName(val value: String)

/**
 * プレイリストの ID。Room の autoGenerate による連番。
 *
 * 数値なので route にそのまま埋めても壊れないが、**例外を作らず符号化する**。
 * 「この引数は生で埋めてよいか」を毎回判断する状態にしないため（docs/adr/0010）。
 */
@JvmInline
value class PlaylistId(val value: Long)
