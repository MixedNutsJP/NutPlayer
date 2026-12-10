package com.mixednuts.nutplayer.tag

import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.tag.TagReader
import com.mixednuts.nutplayer.domain.tag.TrackTags
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.fileSize

/**
 * MP3 を読む（docs/adr/0070 決定6）。
 *
 * タグは [Id3v2]、音の性質は [MpegAudioHeader] が受け持つ。
 * **ここは2つを繋いで [TrackTags] に組むだけ。**
 *
 * ## 先頭だけ読む
 *
 * ジャケットが数 MB 入っていることがあるので、**頭から [HEAD_BYTES] だけ**読む。
 * 1曲 80MB のファイルを丸ごと読むと、2,000 曲のスキャンで 160GB を舐めることになる。
 *
 * ID3v2 がそれより大きければ、**タグは読めるところまで**で諦める
 * （欠けた枠は無かったことになるが、落ちはしない）。
 */
class Mp3TagReader : TagReader {

    override val extensions: Set<String> = setOf("mp3")

    override fun read(path: Path): TrackTags? = runCatching {
        val head = readHead(path)
        if (head.isEmpty()) return null

        val tags = Id3v2.parse(head)
        val tagLength = Id3v2.totalLength(head)

        val audio = MpegAudioHeader.parse(
            data = head,
            from = tagLength,
            // 音声部分の大きさ。**末尾の ID3v1（128 バイト）は誤差として無視する。**
            audioBytes = (path.fileSize() - tagLength).coerceAtLeast(0L),
        )

        TrackTags(
            title = tags.fields[Id3v2.Field.TITLE],
            artist = tags.fields[Id3v2.Field.ARTIST],
            albumArtist = tags.fields[Id3v2.Field.ALBUM_ARTIST],
            album = tags.fields[Id3v2.Field.ALBUM],
            trackNumber = numberOf(tags.fields[Id3v2.Field.TRACK_NUMBER]),
            discNumber = numberOf(tags.fields[Id3v2.Field.DISC_NUMBER]),
            durationSeconds = audio?.durationSeconds,
            codec = AudioCodec.MP3,
            sampleRateHz = audio?.sampleRateHz,
            // MP3 に量子化ビット数の概念は無い（docs/05 の AudioQuality）。
            bitDepth = null,
            channels = audio?.channels,
            bitrateKbps = audio?.bitrateKbps,
            picture = tags.picture,
        )
    }.getOrNull()

    /** 先頭 [HEAD_BYTES] まで。ファイルがそれより小さければ全部。 */
    private fun readHead(path: Path): ByteArray =
        Files.newInputStream(path).buffered().use { stream ->
            stream.readNBytes(HEAD_BYTES)
        }

    /** `"11/15"` → 11、`"04"` → 4。数でなければ null。 */
    private fun numberOf(value: String?): Int? =
        value?.substringBefore('/')?.trim()?.toIntOrNull()

    private companion object {

        /**
         * 先頭から読む量。
         *
         * ID3v2 は既定で 256KB を超えないことが多く、ジャケット込みでもここに収まる。
         * **大きすぎるとスキャンが遅くなり、小さすぎるとタグを取りこぼす。**
         */
        const val HEAD_BYTES = 1024 * 1024
    }
}
