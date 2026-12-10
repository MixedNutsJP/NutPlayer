package com.mixednuts.nutplayer.domain.tag

import com.mixednuts.nutplayer.domain.model.AudioCodec

/**
 * 音源ファイルから読み取った生の値（docs/adr/0070 決定6）。
 *
 * **`Track` ではない。** `Track` は id を持ち、無い値が埋まっている完成品で、
 * こちらは「ファイルにそう書いてあった」だけのもの。
 * 欠けているものは欠けたまま運び、**埋めるのは呼び出し側**
 * （`LocalLibraryScanner` がフォルダ構成から補う）。
 *
 * 空文字と null を区別する。**null は「タグが無い」、空文字は「空で入っていた」。**
 * 後者はファイルがそう書いているので、こちらで直さない。
 */
data class TrackTags(
    val title: String?,
    val artist: String?,
    val albumArtist: String?,
    val album: String?,
    val trackNumber: Int?,
    val discNumber: Int?,
    /** 読み取れなければ null。表示にしか使わないので、無くても一覧は出せる。 */
    val durationSeconds: Double?,
    val codec: AudioCodec,
    val sampleRateHz: Int?,
    /** MP3 など量子化ビット数の概念を持たない形式では null。 */
    val bitDepth: Int?,
    val channels: Int?,
    val bitrateKbps: Int?,
    /** 埋め込みのジャケット。無ければ null（docs/adr/0070 決定8）。 */
    val picture: EmbeddedPicture?,
) {
    companion object {

        /** 何も読めなかったとき。**形式だけは分かっている**ことがある。 */
        fun empty(codec: AudioCodec): TrackTags = TrackTags(
            title = null,
            artist = null,
            albumArtist = null,
            album = null,
            trackNumber = null,
            discNumber = null,
            durationSeconds = null,
            codec = codec,
            sampleRateHz = null,
            bitDepth = null,
            channels = null,
            bitrateKbps = null,
            picture = null,
        )
    }
}

/**
 * 埋め込みのジャケット。
 *
 * **バイト列のまま運ぶ。** 画像にするのはプラットフォーム側の仕事で、
 * `shared` は Android も Skia も知らない（docs/adr/0037）。
 */
data class EmbeddedPicture(
    val bytes: ByteArray,
    /** `image/jpeg` など。分からなければ null。 */
    val mimeType: String?,
) {
    /*
     * ByteArray を持つ data class は equals が参照比較になる。
     * 画像の同一性で比べる場面は無いが、**既定の挙動に驚かないよう**明示する。
     */
    override fun equals(other: Any?): Boolean =
        this === other || (other is EmbeddedPicture && mimeType == other.mimeType && bytes.contentEquals(other.bytes))

    override fun hashCode(): Int = 31 * bytes.contentHashCode() + (mimeType?.hashCode() ?: 0)
}
