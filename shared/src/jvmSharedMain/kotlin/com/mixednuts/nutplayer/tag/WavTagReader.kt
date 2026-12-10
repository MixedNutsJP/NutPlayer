package com.mixednuts.nutplayer.tag

import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.tag.AudioFileRef
import com.mixednuts.nutplayer.domain.tag.TagReader
import com.mixednuts.nutplayer.domain.tag.TrackTags

/**
 * WAV を読む（docs/adr/0070 決定6）。
 *
 * **「タグが無いもの」として扱わない。** 今後増える見込みがあり、
 * 実際には2通りの入れ方がある。
 *
 * | チャンク | 中身 |
 * |---|---|
 * | `fmt ` | レート・ビット深度・チャンネル数（**必ずある**） |
 * | `data` | 音声の大きさ。`fmt ` と合わせて長さが出る |
 * | `LIST`-`INFO` | 昔からあるタグ。**CP932 がそのまま入っていることが多い** |
 * | `id3 ` | 中身は MP3 と同じ ID3v2。[Id3v2] をそのまま呼ぶ |
 *
 * ```
 * "RIFF" [4]全体の長さ "WAVE"
 *   [4]チャンク名 [4]長さ [n]中身   ← 奇数長なら 1 バイトの詰め物
 *   …
 * ```
 *
 * **長さが奇数のチャンクの後ろには詰め物が1バイト入る。**
 * 足し忘れると、次のチャンク名が1バイトずれて読めなくなる。
 */
class WavTagReader : TagReader {

    override val extensions: Set<String> = setOf("wav")

    override fun read(file: AudioFileRef): TrackTags? = runCatching {
        val head = file.openStream().buffered().use { it.readNBytes(HEAD_BYTES) }
        if (head.size < HEADER_BYTES || !isRiffWave(head)) return null

        val chunks = collect(head, offset = HEADER_BYTES, into = Chunks())
        buildTags(chunks)
    }.getOrNull()

    private fun buildTags(chunks: Chunks): TrackTags {
        val format = chunks.format?.let(::parseFormat)

        /*
         * **`id3 ` を先に採る。** `LIST`-`INFO` より表現が豊かで、
         * ALBUMARTIST（本アプリの集約キー。docs/adr/0003）を持てる。
         * `LIST`-`INFO` には対応する項目が無い。
         */
        val id3 = chunks.id3?.let(Id3v2::parse)
        val info = chunks.info?.let(::parseInfo).orEmpty()

        val duration = format?.let { spec ->
            chunks.dataBytes
                ?.takeIf { spec.byteRate > 0 }
                ?.let { it.toDouble() / spec.byteRate }
        }

        return TrackTags(
            title = id3?.fields?.get(Id3v2.Field.TITLE) ?: info["inam"],
            artist = id3?.fields?.get(Id3v2.Field.ARTIST) ?: info["iart"],
            // LIST-INFO に ALBUMARTIST は無い。**無理に artist で埋めない**（集約が狂う）。
            albumArtist = id3?.fields?.get(Id3v2.Field.ALBUM_ARTIST),
            album = id3?.fields?.get(Id3v2.Field.ALBUM) ?: info["iprd"],
            trackNumber = numberOf(id3?.fields?.get(Id3v2.Field.TRACK_NUMBER) ?: info["itrk"]),
            discNumber = numberOf(id3?.fields?.get(Id3v2.Field.DISC_NUMBER)),
            durationSeconds = duration?.takeIf { it > 0.0 },
            codec = AudioCodec.WAV,
            sampleRateHz = format?.sampleRateHz,
            bitDepth = format?.bitDepth,
            channels = format?.channels,
            bitrateKbps = format?.byteRate?.takeIf { it > 0 }?.let { it * 8 / 1000 },
            picture = id3?.picture,
        )
    }

    /** **状態を引数で持ち回る**（docs/06 §1.2）。 */
    private tailrec fun collect(data: ByteArray, offset: Int, into: Chunks): Chunks {
        if (offset + 8 > data.size) return into

        val name = String(data, offset, 4, Charsets.US_ASCII)
        val length = uint32(data, offset + 4) ?: return into
        if (length < 0) return into

        val body = offset + 8
        val available = minOf(length, data.size - body)
        if (available < 0) return into

        val next = when {
            name == "fmt " -> into.copy(format = data.copyOfRange(body, body + available))
            // **中身は読まない。** 音声そのものは要らず、大きさだけが欲しい。
            name == "data" -> into.copy(dataBytes = length.toLong())
            name == "id3 " || name == "ID3 " -> into.copy(id3 = data.copyOfRange(body, body + available))
            name == "LIST" && isInfoList(data, body, available) ->
                into.copy(info = data.copyOfRange(body + 4, body + available))
            else -> into
        }

        // **奇数長の後ろには詰め物が1バイト。** 足さないと次の名前がずれる。
        val advance = length + (length and 1)
        return collect(data, body + advance, next)
    }

    /**
     * `fmt ` チャンク。
     *
     * ```
     * [2]様式 [2]チャンネル数 [4]レート [4]毎秒バイト数 [2]ブロック境界 [2]ビット深度
     * ```
     *
     * **すべてリトルエンディアン**（チャンク名と長さは並び順、値は LE）。
     */
    private fun parseFormat(data: ByteArray): Format? {
        if (data.size < 16) return null
        return Format(
            channels = uint16le(data, 2),
            sampleRateHz = uint32le(data, 4) ?: return null,
            byteRate = uint32le(data, 8) ?: return null,
            bitDepth = uint16le(data, 14).takeIf { it > 0 },
        )
    }

    /**
     * `LIST`-`INFO` の中身。`INAM`・`IART`・`IPRD` などが並ぶ。
     *
     * 値は NUL 終端の文字列で、**文字コードの宣言が無い。**
     * [TagText] に判定させる（CP932 がそのまま入っていることが多い）。
     */
    private tailrec fun parseInfo(
        data: ByteArray,
        offset: Int = 0,
        into: MutableMap<String, String> = LinkedHashMap(),
    ): Map<String, String> {
        if (offset + 8 > data.size) return into

        val key = String(data, offset, 4, Charsets.US_ASCII).lowercase()
        val length = uint32le(data, offset + 4) ?: return into
        val body = offset + 8
        if (length < 0 || body + length > data.size) return into

        TagText.decode(data.copyOfRange(body, body + length))
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { if (!into.containsKey(key)) into[key] = it }

        return parseInfo(data, body + length + (length and 1), into)
    }

    private fun isRiffWave(data: ByteArray): Boolean =
        String(data, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(data, 8, 4, Charsets.US_ASCII) == "WAVE"

    private fun isInfoList(data: ByteArray, body: Int, available: Int): Boolean =
        available >= 4 && String(data, body, 4, Charsets.US_ASCII) == "INFO"

    /** RIFF のチャンク長はリトルエンディアン。 */
    private fun uint32(data: ByteArray, offset: Int): Int? = uint32le(data, offset)

    private fun uint32le(data: ByteArray, offset: Int): Int? {
        if (offset + 4 > data.size) return null
        return (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or
            ((data[offset + 3].toInt() and 0xFF) shl 24)
    }

    private fun uint16le(data: ByteArray, offset: Int): Int {
        if (offset + 2 > data.size) return 0
        return (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)
    }

    private fun numberOf(value: String?): Int? =
        value?.substringBefore('/')?.trim()?.toIntOrNull()

    private data class Format(
        val channels: Int,
        val sampleRateHz: Int,
        val byteRate: Int,
        val bitDepth: Int?,
    )

    private data class Chunks(
        val format: ByteArray? = null,
        val info: ByteArray? = null,
        val id3: ByteArray? = null,
        val dataBytes: Long? = null,
    ) {
        /** ByteArray を持つので、既定の参照比較に驚かないよう明示する。 */
        override fun equals(other: Any?): Boolean = this === other

        override fun hashCode(): Int = System.identityHashCode(this)
    }

    private companion object {

        /** `RIFF` + 長さ + `WAVE`。 */
        const val HEADER_BYTES = 12

        /**
         * 先頭から読む量。
         *
         * **`data` チャンクは読まない**（名前と長さだけ見て飛ばす）が、
         * タグが `data` の後ろに置かれている WAV があるため、
         * ここに収まらない位置のタグは取りこぼす。長さの計算には影響しない。
         */
        const val HEAD_BYTES = 1024 * 1024
    }
}
