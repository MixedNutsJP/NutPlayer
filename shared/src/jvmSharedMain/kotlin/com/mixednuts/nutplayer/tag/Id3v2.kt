package com.mixednuts.nutplayer.tag

import com.mixednuts.nutplayer.domain.tag.EmbeddedPicture
import java.nio.charset.Charset

/**
 * ID3v2 の解析（docs/adr/0070 決定6）。
 *
 * **3つの版を1か所で吸う。** 版ごとに枠の大きさも長さの数え方も違う。
 *
 * | | 枠 ID | 長さ | 枠ごとの旗 |
 * |---|---|---|---|
 * | v2.2 | 3文字 | 3バイト・**素の整数** | 無し |
 * | v2.3 | 4文字 | 4バイト・**素の整数** | 2バイト |
 * | v2.4 | 4文字 | 4バイト・**同期安全整数** | 2バイト |
 *
 * **v2.3 の長さを同期安全整数として読むと、ほとんどの枠がずれる。**
 * 128 バイトを超えた時点で値が変わるので、短い曲名では気づけない。
 *
 * WAV の `id3 ` チャンクも中身はこれなので、[parse] を直接呼べる
 * （docs/adr/0070 決定6）。
 */
object Id3v2 {

    /** 解析した結果。**値は文字列、絵だけ別**。 */
    data class Tags(
        val fields: Map<Field, String>,
        val picture: EmbeddedPicture?,
    ) {
        companion object {
            val Empty: Tags = Tags(emptyMap(), null)
        }
    }

    /**
     * 欲しい枠だけを名前で持つ。
     *
     * **`Map<String, String>` で生の枠 ID を持ち回らない。** 版ごとに ID が違うので、
     * 呼び出し側が3通りの綴りを知ることになる（docs/06 §1）。
     */
    enum class Field(internal val v22: String, internal val v23: String) {
        TITLE("TT2", "TIT2"),
        ARTIST("TP1", "TPE1"),
        ALBUM_ARTIST("TP2", "TPE2"),
        ALBUM("TAL", "TALB"),
        TRACK_NUMBER("TRK", "TRCK"),
        DISC_NUMBER("TPA", "TPOS"),
        ;

        internal fun idFor(majorVersion: Int): String = if (majorVersion <= 2) v22 else v23
    }

    /**
     * タグ全体の長さ（ヘッダ 10 バイトを含む）。ID3v2 が無ければ 0。
     *
     * **音声の開始位置を知るために要る。** MP3 の長さをビットレートから出すとき、
     * タグのぶんを引かないと曲が長く出る。
     */
    fun totalLength(data: ByteArray): Int {
        if (!hasHeader(data)) return 0
        val size = synchsafe(data, SIZE_OFFSET) ?: return 0
        val footer = if ((data[FLAGS_OFFSET].toInt() and FLAG_FOOTER) != 0) HEADER_BYTES else 0
        return HEADER_BYTES + size + footer
    }

    /** 解析する。**ID3v2 が無ければ空。投げない。** */
    fun parse(data: ByteArray): Tags {
        if (!hasHeader(data)) return Tags.Empty

        val major = data[VERSION_OFFSET].toInt() and 0xFF
        if (major < 2 || major > 4) return Tags.Empty

        val declaredSize = synchsafe(data, SIZE_OFFSET) ?: return Tags.Empty
        val end = minOf(HEADER_BYTES + declaredSize, data.size)

        /*
         * **非同期化（unsynchronisation）は扱わない。**
         * v2.4 ではほぼ使われず、v2.3 でも稀。掛かっていると枠の長さがずれるが、
         * その場合は枠 ID が文字として読めなくなるので、
         * [readFrames] が**そこで打ち切る**（誤った値を返すより止まる方がよい）。
         */
        val start = HEADER_BYTES + extendedHeaderLength(data, major)

        return readFrames(data, start, end, major, Collected())
            .let { Tags(fields = it.fields, picture = it.picture) }
    }

    /** **状態を引数で持ち回る**（docs/06 §1.2）。 */
    private tailrec fun readFrames(
        data: ByteArray,
        offset: Int,
        end: Int,
        major: Int,
        into: Collected,
    ): Collected {
        val idLength = if (major <= 2) 3 else 4
        val sizeLength = if (major <= 2) 3 else 4
        val flagsLength = if (major <= 2) 0 else 2
        val headerLength = idLength + sizeLength + flagsLength

        if (offset + headerLength > end) return into

        val id = String(data, offset, idLength, Charsets.US_ASCII)
        // 詰め物（NUL）に入った。ここから先は枠ではない。
        if (id.isBlank() || !id.all { it.isLetterOrDigit() }) return into

        val size = when {
            major <= 2 -> uint24(data, offset + idLength)
            // **v2.3 は素の整数、v2.4 は同期安全整数。** ここを取り違えると全部ずれる。
            major == 3 -> uint32(data, offset + idLength)
            else -> synchsafe(data, offset + idLength)
        } ?: return into

        val body = offset + headerLength
        if (size < 0 || body + size > end) return into

        val next = absorb(into, id, data, body, size, major)
        return readFrames(data, body + size, end, major, next)
    }

    private fun absorb(
        into: Collected,
        id: String,
        data: ByteArray,
        body: Int,
        size: Int,
        major: Int,
    ): Collected {
        val pictureId = if (major <= 2) "PIC" else "APIC"
        if (id == pictureId) {
            if (into.picture != null) return into
            return into.copy(picture = parsePicture(data, body, size, major))
        }

        val field = Field.entries.firstOrNull { it.idFor(major) == id } ?: return into
        // **最初のものを残す。** 同じ枠が2つある壊れたファイルがある。
        if (into.fields.containsKey(field)) return into

        val text = decodeText(data, body, size) ?: return into
        if (text.isBlank()) return into
        return into.copy(fields = into.fields + (field to text))
    }

    /**
     * 本文の最初の1バイトが**文字コードの宣言**。
     *
     * | 値 | 宣言 |
     * |---|---|
     * | 0 | ISO-8859-1 |
     * | 1 | UTF-16（BOM 付き） |
     * | 2 | UTF-16BE（BOM 無し。v2.4） |
     * | 3 | UTF-8（v2.4） |
     *
     * **宣言 0 を信じない。** ISO-8859-1 は**どんなバイト列でも必ず復号に成功する**ため、
     * 「読めなかったら別の文字コード」という救済が働かない。
     * 日本語環境の道具は CP932 を書いておきながら 0 と宣言することが多く、
     * そのまま読むと**全部化ける**。[TagText] の厳密な判定へ回す。
     *
     * 逆に、本物の Latin-1（`Café` など）が CP932 として読めてしまう場合がある。
     * **本ライブラリは日本語が主なので、そちらを優先する**（docs/adr/0070 決定7）。
     */
    private fun decodeText(data: ByteArray, body: Int, size: Int): String? {
        if (size <= 1) return null
        val encoding = data[body].toInt() and 0xFF
        val payload = data.copyOfRange(body + 1, body + size)

        return when (encoding) {
            ENCODING_UTF16_BOM -> TagText.decode(payload, Charsets.UTF_16)
            ENCODING_UTF16_BE -> TagText.decode(payload, Charsets.UTF_16BE)
            ENCODING_UTF8 -> TagText.decode(payload, Charsets.UTF_8)
            // 宣言 0。**信じずに判定し直す。** 最後の手段として Latin-1。
            else -> TagText.decode(payload) ?: TagText.decode(payload, LATIN_1)
        }?.trim()
    }

    /**
     * `APIC` / `PIC`。
     *
     * ```
     * APIC: [1]文字コード [n]MIME(NUL 終端) [1]種別 [n]説明(NUL 終端) [n]画像
     * PIC : [1]文字コード [3]形式       [1]種別 [n]説明(NUL 終端) [n]画像
     * ```
     */
    private fun parsePicture(data: ByteArray, body: Int, size: Int, major: Int): EmbeddedPicture? {
        if (size < 4) return null
        val end = body + size
        val encoding = data[body].toInt() and 0xFF

        val afterMime: Int
        val mime: String?
        if (major <= 2) {
            mime = String(data, body + 1, 3, Charsets.US_ASCII).lowercase()
                .let { if (it == "png") "image/png" else "image/jpeg" }
            afterMime = body + 4
        } else {
            val terminator = indexOfZero(data, body + 1, end) ?: return null
            mime = String(data, body + 1, terminator - (body + 1), Charsets.US_ASCII)
            afterMime = terminator + 1
        }

        // 種別の 1 バイトを飛ばし、説明の終端を探す。
        val descriptionStart = afterMime + 1
        if (descriptionStart >= end) return null

        val imageStart = when (encoding) {
            // UTF-16 の終端は NUL 2つ。奇数位置で切ると画像の先頭が1バイトずれる。
            ENCODING_UTF16_BOM, ENCODING_UTF16_BE ->
                (indexOfDoubleZero(data, descriptionStart, end) ?: return null) + 2
            else -> (indexOfZero(data, descriptionStart, end) ?: return null) + 1
        }
        if (imageStart >= end) return null

        return EmbeddedPicture(
            bytes = data.copyOfRange(imageStart, end),
            mimeType = mime?.takeIf { it.isNotBlank() },
        )
    }

    private fun hasHeader(data: ByteArray): Boolean =
        data.size >= HEADER_BYTES && data[0] == 0x49.toByte() && data[1] == 0x44.toByte() &&
            data[2] == 0x33.toByte()

    private fun extendedHeaderLength(data: ByteArray, major: Int): Int {
        if (major < 3) return 0
        if ((data[FLAGS_OFFSET].toInt() and FLAG_EXTENDED) == 0) return 0

        // v2.3 は「続く長さ」、v2.4 は「自身を含む長さ」。どちらも 4 バイト前置。
        val declared = if (major == 3) uint32(data, HEADER_BYTES) else synchsafe(data, HEADER_BYTES)
        val length = declared ?: return 0
        return if (major == 3) length + 4 else length
    }

    /**
     * 同期安全整数。**各バイトの最上位ビットを使わない** 7bit × 4 = 28bit。
     * 音声の同期語と見分けが付かなくなるのを避けるための仕組み。
     */
    private fun synchsafe(data: ByteArray, offset: Int): Int? {
        if (offset + 4 > data.size) return null
        return (0 until 4).fold(0) { acc, index ->
            val byte = data[offset + index].toInt() and 0xFF
            // 最上位ビットが立っていたら同期安全整数ではない。素直に諦める。
            if ((byte and 0x80) != 0) return null
            (acc shl 7) or byte
        }
    }

    private fun uint32(data: ByteArray, offset: Int): Int? {
        if (offset + 4 > data.size) return null
        return (0 until 4).fold(0) { acc, index -> (acc shl 8) or (data[offset + index].toInt() and 0xFF) }
    }

    private fun uint24(data: ByteArray, offset: Int): Int? {
        if (offset + 3 > data.size) return null
        return (0 until 3).fold(0) { acc, index -> (acc shl 8) or (data[offset + index].toInt() and 0xFF) }
    }

    private fun indexOfZero(data: ByteArray, from: Int, end: Int): Int? =
        (from until end).firstOrNull { data[it] == ZERO }

    private fun indexOfDoubleZero(data: ByteArray, from: Int, end: Int): Int? =
        (from until end - 1).firstOrNull { data[it] == ZERO && data[it + 1] == ZERO }

    private data class Collected(
        val fields: Map<Field, String> = emptyMap(),
        val picture: EmbeddedPicture? = null,
    )

    private const val HEADER_BYTES = 10
    private const val VERSION_OFFSET = 3
    private const val FLAGS_OFFSET = 5
    private const val SIZE_OFFSET = 6

    private const val FLAG_EXTENDED = 0x40
    private const val FLAG_FOOTER = 0x10

    private const val ENCODING_UTF16_BOM = 1
    private const val ENCODING_UTF16_BE = 2
    private const val ENCODING_UTF8 = 3

    private const val ZERO: Byte = 0

    private val LATIN_1: Charset = Charsets.ISO_8859_1
}
