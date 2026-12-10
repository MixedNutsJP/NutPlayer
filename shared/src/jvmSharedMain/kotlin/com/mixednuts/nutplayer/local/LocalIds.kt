package com.mixednuts.nutplayer.local

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.TrackId
import java.security.MessageDigest

/**
 * オフラインの id を作る（docs/adr/0070 決定3、docs/05 §5.1）。
 *
 * **サーバが id をくれないので、こちらで作る。**
 *
 * ## 連番にしない
 *
 * 連番だと**再スキャンのたびに id が変わる。**
 * プレイリストは素の `Long` を持っている（docs/05 §1.2）ので、
 * **別の曲を指し、黙って違う曲が鳴る。** 落ちないので気づけない。
 *
 * 内容から決めれば、曲を足しても消しても**他の曲の id は動かない。**
 * サーバが `AlbumId` で既にやっていることを `TrackId` にも適用する。
 *
 * ## オンラインの id と衝突しないのか
 *
 * **する可能性はあるが、問題にならない。** 両者は入れ物ごと分かれていて
 * （docs/adr/0070 決定2）、同じ数が同じ表に並ぶことが無い。
 */
object LocalIds {

    /**
     * 相対パスから曲の id を作る。
     *
     * `md5(相対パス)` の**先頭 8 バイトを符号付き `Long`** として読む。
     *
     * **区切りは `/` に揃える。** Windows の `\` のまま作ると、
     * 同じ曲が OS をまたいだときに別の id になる。
     *
     * **ルートを変えると id は全部変わる**（相対パスが変わるため）。
     */
    fun trackId(relativePath: String): TrackId {
        val digest = md5(relativePath.replace('\\', '/'))
        return TrackId((0 until 8).fold(0L) { acc, i -> (acc shl 8) or (digest[i].toLong() and 0xFF) })
    }

    /**
     * アルバムの id。**サーバと同じ規則**にする。
     *
     * `md5(album_artist + U+001F + album)` の先頭 16 桁
     * （docs/04-api-design.md の `album_id`）。
     *
     * 同じ規則にしてあるのは、M3U をまたいだ行き来で照合の段2
     * （`album_id` 一致）を効かせるため（docs/adr/0017）。
     * **ここを変えると、オンラインで書き出した M3U がオフラインで畳めなくなる。**
     */
    fun albumId(albumArtist: ArtistName, album: String): AlbumId {
        val digest = md5(albumArtist.value + SEPARATOR + album)
        return AlbumId(digest.take(HEX_BYTES).joinToString("") { "%02x".format(it) })
    }

    private fun md5(value: String): ByteArray =
        MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))

    /**
     * サーバと同じ区切り（U+001F・単位分離符）。曲名には出てこない。
     *
     * **文字リテラルで書かない。** ソースに生の制御文字が混ざると、
     * テキストとして扱えないファイルになる（2026-12-10 に一度やった）。
     */
    private val SEPARATOR: String = UNIT_SEPARATOR_CODE.toChar().toString()

    private const val UNIT_SEPARATOR_CODE = 0x1F

    /** 先頭 16 桁 = 8 バイト。 */
    private const val HEX_BYTES = 8
}
