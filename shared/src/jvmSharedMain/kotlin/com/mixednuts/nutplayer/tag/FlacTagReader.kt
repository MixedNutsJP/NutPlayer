package com.mixednuts.nutplayer.tag

import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.tag.EmbeddedPicture
import com.mixednuts.nutplayer.domain.tag.AudioFileRef
import com.mixednuts.nutplayer.domain.tag.TagReader
import com.mixednuts.nutplayer.domain.tag.TrackTags
import java.io.DataInputStream

/**
 * FLAC を読む（docs/adr/0070 決定6）。
 *
 * ```
 * "fLaC"
 * [1] 最終ブロックか(1bit) + 種別(7bit)
 * [3] 中身の長さ（ビッグエンディアン）
 * [n] 中身
 * …（最終ブロックまで）
 * 音声データ
 * ```
 *
 * 見るのは3種類だけ。**音声データまでは読まない。**
 *
 * | 種別 | 何が分かるか |
 * |---|---|
 * | 0 `STREAMINFO` | レート・ビット深度・チャンネル数・総サンプル数（＝長さ） |
 * | 4 `VORBIS_COMMENT` | タグ（[VorbisComment]） |
 * | 6 `PICTURE` | 埋め込みジャケット |
 *
 * **`STREAMINFO` は必ず先頭**と決まっているが、他の順序は決まっていない。
 * 最終ブロックまで舐める。
 */
class FlacTagReader : TagReader {

    override val extensions: Set<String> = setOf("flac")

    override fun read(file: AudioFileRef): TrackTags? = runCatching {
        file.openStream().buffered().use { stream ->
            val input = DataInputStream(stream)

            val magic = ByteArray(MAGIC.size)
            input.readFully(magic)
            if (!magic.contentEquals(MAGIC)) return null

            val blocks = readBlocks(input, into = Blocks())
            buildTags(blocks)
        }
    }.getOrNull()

    /**
     * メタデータブロックを順に読む。**状態を引数で持ち回る**（docs/06 §1.2）。
     *
     * 興味の無いブロックは `skipNBytes` で飛ばす。`PADDING` は数 KB あることがあり、
     * 読んで捨てると無駄が出る。
     */
    private tailrec fun readBlocks(input: DataInputStream, into: Blocks): Blocks {
        val header = runCatching { input.readUnsignedByte() }.getOrNull() ?: return into
        val isLast = (header and LAST_BLOCK_FLAG) != 0
        val type = header and BLOCK_TYPE_MASK

        val length = runCatching { readUInt24(input) }.getOrNull() ?: return into
        if (length < 0) return into

        val next = when (type) {
            TYPE_STREAM_INFO -> into.copy(streamInfo = readExactly(input, length))
            TYPE_VORBIS_COMMENT -> into.copy(comment = readExactly(input, length))
            TYPE_PICTURE -> into.copy(picture = readExactly(input, length))
            else -> {
                input.skipNBytes(length.toLong())
                into
            }
        }

        // **欲しいものが揃ったら打ち切る。** 後ろに巨大な PADDING があっても読まない。
        if (isLast || next.isComplete) return next
        return readBlocks(input, next)
    }

    private fun buildTags(blocks: Blocks): TrackTags {
        val info = blocks.streamInfo?.let(::parseStreamInfo)
        val fields = blocks.comment?.let(VorbisComment::parse).orEmpty()

        return TrackTags(
            title = fields["title"],
            artist = fields["artist"],
            albumArtist = fields["albumartist"],
            album = fields["album"],
            // "11/15" のような書き方があるので、スラッシュの前を採る（nas_lib.py と同じ）。
            trackNumber = numberOf(fields["tracknumber"]),
            discNumber = numberOf(fields["discnumber"]),
            durationSeconds = info?.durationSeconds,
            codec = AudioCodec.FLAC,
            sampleRateHz = info?.sampleRateHz,
            bitDepth = info?.bitDepth,
            channels = info?.channels,
            // FLAC は可変ビットレート。平均は出せるが STREAMINFO には無いので持たない。
            bitrateKbps = null,
            picture = blocks.picture?.let(::parsePicture),
        )
    }

    /**
     * `STREAMINFO`（34 バイト固定）。欲しいのは末尾の詰め込まれた部分だけ。
     *
     * ```
     * [0..9]   最小/最大ブロックサイズ、最小/最大フレームサイズ
     * [10..17] レート(20bit) + チャンネル数-1(3bit) + ビット深度-1(5bit) + 総サンプル数(36bit)
     * [18..33] MD5
     * ```
     *
     * **ビット境界がバイト境界に乗っていない。** 64bit に寄せてから切り出す。
     */
    private fun parseStreamInfo(data: ByteArray): StreamInfo? {
        if (data.size < STREAM_INFO_BYTES) return null

        val packed = (10..17).fold(0L) { acc, index -> (acc shl 8) or (data[index].toLong() and 0xFF) }

        val sampleRateHz = (packed ushr 44).toInt() and 0xFFFFF
        val channels = ((packed ushr 41).toInt() and 0x7) + 1
        val bitDepth = ((packed ushr 36).toInt() and 0x1F) + 1
        val totalSamples = packed and 0xF_FFFF_FFFFL

        if (sampleRateHz <= 0) return null

        return StreamInfo(
            sampleRateHz = sampleRateHz,
            channels = channels,
            bitDepth = bitDepth,
            // 総サンプル数 0 は「不明」を意味する（規格どおり）。長さを 0 と言わない。
            durationSeconds = if (totalSamples > 0L) totalSamples.toDouble() / sampleRateHz else null,
        )
    }

    /**
     * `PICTURE` ブロック。
     *
     * ```
     * [4] 種別   [4] MIME の長さ  [n] MIME
     * [4] 説明の長さ [n] 説明
     * [4] 幅 [4] 高さ [4] 色深度 [4] 色数
     * [4] 画像の長さ [n] 画像
     * ```
     *
     * **すべてビッグエンディアン**（VORBIS_COMMENT のリトルエンディアンと逆）。
     * ここを取り違えると、長さが桁違いの値になって何も読めない。
     */
    private fun parsePicture(data: ByteArray): EmbeddedPicture? {
        val mimeLength = readUInt32(data, 4) ?: return null
        val mimeEnd = 8L + mimeLength
        val mime = sliceOrNull(data, 8L, mimeEnd)?.toString(Charsets.US_ASCII)

        val descriptionLength = readUInt32(data, mimeEnd) ?: return null
        val afterDescription = mimeEnd + 4L + descriptionLength

        // 幅・高さ・色深度・色数の 16 バイトを飛ばす。
        val imageLengthAt = afterDescription + 16L
        val imageLength = readUInt32(data, imageLengthAt) ?: return null
        val imageStart = imageLengthAt + 4L

        val bytes = sliceOrNull(data, imageStart, imageStart + imageLength) ?: return null
        if (bytes.isEmpty()) return null

        return EmbeddedPicture(bytes = bytes, mimeType = mime?.takeIf { it.isNotBlank() })
    }

    private fun sliceOrNull(data: ByteArray, from: Long, to: Long): ByteArray? {
        if (from < 0L || to < from || to > data.size) return null
        return data.copyOfRange(from.toInt(), to.toInt())
    }

    /** ビッグエンディアンの 32bit を**符号なしで**読む。 */
    private fun readUInt32(data: ByteArray, offset: Long): Long? {
        if (offset < 0L || offset + 4L > data.size) return null
        val at = offset.toInt()
        return ((data[at].toLong() and 0xFF) shl 24) or
            ((data[at + 1].toLong() and 0xFF) shl 16) or
            ((data[at + 2].toLong() and 0xFF) shl 8) or
            (data[at + 3].toLong() and 0xFF)
    }

    private fun readUInt24(input: DataInputStream): Int =
        (input.readUnsignedByte() shl 16) or (input.readUnsignedByte() shl 8) or input.readUnsignedByte()

    /** 読み切れなければ例外。呼び出し側の `runCatching` が受ける。 */
    private fun readExactly(input: DataInputStream, length: Int): ByteArray {
        val buffer = ByteArray(length)
        input.readFully(buffer)
        return buffer
    }

    /** `"11/15"` → 11、`"04"` → 4。数でなければ null。 */
    private fun numberOf(value: String?): Int? =
        value?.substringBefore('/')?.trim()?.toIntOrNull()

    private data class StreamInfo(
        val sampleRateHz: Int,
        val channels: Int,
        val bitDepth: Int,
        val durationSeconds: Double?,
    )

    private data class Blocks(
        val streamInfo: ByteArray? = null,
        val comment: ByteArray? = null,
        val picture: ByteArray? = null,
    ) {
        val isComplete: Boolean get() = streamInfo != null && comment != null && picture != null

        /** ByteArray を持つので、既定の参照比較に驚かないよう明示する。 */
        override fun equals(other: Any?): Boolean = this === other

        override fun hashCode(): Int = System.identityHashCode(this)
    }

    private companion object {

        /** `fLaC`。 */
        val MAGIC = byteArrayOf(0x66, 0x4C, 0x61, 0x43)

        const val LAST_BLOCK_FLAG = 0x80
        const val BLOCK_TYPE_MASK = 0x7F

        const val TYPE_STREAM_INFO = 0
        const val TYPE_VORBIS_COMMENT = 4
        const val TYPE_PICTURE = 6

        const val STREAM_INFO_BYTES = 34
    }
}
