package com.mixednuts.nutplayer.local

import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.model.AudioQuality
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.tag.TagReader
import com.mixednuts.nutplayer.domain.tag.TrackTags
import com.mixednuts.nutplayer.tag.FlacTagReader
import com.mixednuts.nutplayer.tag.Mp3TagReader
import com.mixednuts.nutplayer.tag.WavTagReader

/**
 * 歩いて見つけた音源から [Track] を作る（docs/adr/0070、歩き方は docs/adr/0076 決定3）。
 *
 * ```
 * ルート/シリーズ/アルバム/曲.flac
 *       └ series  └ album 相当（タグが無いときの当て）
 * ```
 *
 * **永続化しない。起動のたびに歩く**（docs/adr/0070 決定9）。
 * 速さが理由ではなく、**古くならない**のが理由。手元のファイルは
 * アプリの外で足され・消され・書き換えられる。
 *
 * ## 歩き方は持たない
 *
 * **どう歩くかは [AudioFileWalker] に出した**（docs/adr/0076 決定3）。
 * Windows はファイルシステム、Android は SAF で、**パスでは歩けない。**
 * ここに残したのは「索引と突き合わせる」と「[Track] を組み立てる」の2つで、
 * **そちらが本体。**
 *
 * ## タグが無くても諦めない
 *
 * 読み手を持たない形式（`.m4a` など）や、タグが空のファイルでも
 * **一覧には出す**（docs/adr/0070 決定10）。
 * 欠けた値は**フォルダ構成から埋める。** 黙って外すと
 * 「取り込めていない」と「対応していない」が区別できなくなる。
 */
class LocalLibraryScanner(
    private val readers: List<TagReader> = listOf(FlacTagReader(), Mp3TagReader(), WavTagReader()),
) {
    private val readerByExtension: Map<String, TagReader> =
        readers.flatMap { reader -> reader.extensions.map { it to reader } }.toMap()

    /**
     * [walker] が返すものを [Track] にする。**読めないファイルは飛ばし、投げない。**
     *
     * **[previous] と一致したファイルはタグを読み直さない**（docs/adr/0070 決定9）。
     * 歩くのは毎回なので、足された・消えたファイルはその場で分かる。
     *
     * 返りの順序は決めない（並べるのは `InMemoryLibrary` の仕事）。
     */
    fun scan(walker: AudioFileWalker, previous: List<ScannedTrack> = emptyList()): List<ScannedTrack> {
        val known = previous.associateBy { it.relativePath }
        return walker.walk()
            .mapNotNull { file -> runCatching { toScanned(file, known) }.getOrNull() }
            .toList()
    }

    /** 1ファイル。**前回と同じなら、タグを読まずに前回の値を返す。** */
    private fun toScanned(file: WalkedFile, known: Map<String, ScannedTrack>): ScannedTrack {
        known[file.relativePath]
            ?.takeIf { it.matches(file.sizeBytes, file.lastModifiedMillis) }
            ?.let { return it }

        return ScannedTrack(
            relativePath = file.relativePath,
            sizeBytes = file.sizeBytes,
            lastModifiedMillis = file.lastModifiedMillis,
            track = toTrack(file),
        )
    }

    private fun toTrack(file: WalkedFile): Track {
        val relativePath = file.relativePath
        val parts = relativePath.split('/')

        /*
         * **拡張子は [WalkedFile.ref] のファイル名から取る**（docs/adr/0076 決定3）。
         *
         * 相対パスの最後の点から後ろを取ると、`μ's Complete BEST BOX Chapter.07/…`
         * のような**点を含むフォルダ名**で `07/…` を掴む。
         */
        val extension = file.ref.fileName.substringAfterLast('.', "").lowercase()
        val tags = readerByExtension[extension]?.read(file.ref)
            ?: TrackTags.empty(AudioCodec.fromExtension(extension))

        /*
         * **タグ > フォルダ構成 > ファイル名** の順で埋める。
         *
         * ALBUMARTIST は一覧の集約キー（docs/adr/0003）なので、
         * 空のままにすると**無題のアーティストが1つできて全部そこへ入る。**
         */
        val series = parts.getOrNull(0)?.takeIf { parts.size > 1 }.orEmpty()
        val albumTitle = tags.album?.takeIf { it.isNotBlank() }
            ?: parts.getOrNull(parts.size - 2)?.takeIf { parts.size > 1 }
            ?: series
        val albumArtist = ArtistName(
            tags.albumArtist?.takeIf { it.isNotBlank() }
                ?: tags.artist?.takeIf { it.isNotBlank() }
                ?: series.takeIf { it.isNotBlank() }
                ?: UNKNOWN_ARTIST,
        )

        return Track(
            id = LocalIds.trackId(relativePath),
            title = tags.title?.takeIf { it.isNotBlank() } ?: file.ref.fileName.substringBeforeLast('.'),
            artist = tags.artist?.takeIf { it.isNotBlank() } ?: albumArtist.value,
            albumId = LocalIds.albumId(albumArtist, albumTitle),
            albumTitle = albumTitle,
            albumArtist = albumArtist,
            series = series,
            relativePath = relativePath,
            discNumber = tags.discNumber,
            trackNumber = tags.trackNumber,
            // 読めなければ 0。**長さ 0 を「不明」として画面が扱う**（既存の挙動と同じ）。
            durationSeconds = tags.durationSeconds ?: 0.0,
            quality = AudioQuality(
                codec = tags.codec,
                sampleRateHz = tags.sampleRateHz ?: 0,
                bitDepth = tags.bitDepth,
                channels = tags.channels ?: 2,
                bitrateKbps = tags.bitrateKbps,
            ),
            // ジャケットは埋め込みか、同じフォルダの画像。**ここでは画像を読まない**
            // （2,000 曲ぶんの画像を抱えることになる）。有無だけを言う。
            hasArtwork = tags.picture != null,
        )
    }

    companion object {

        /**
         * 既定で拾う拡張子。
         *
         * **鳴らせるかとは別。** `m4a` は Windows では鳴らないが、
         * 一覧には出して「非対応フォーマットです」と言う（docs/adr/0070 決定10）。
         * **Android では鳴る**（docs/adr/0076 決定8）。
         */
        val DEFAULT_EXTENSIONS: Set<String> = setOf("flac", "mp3", "wav", "wave", "m4a", "aac", "mp4")

        /** ALBUMARTIST も ARTIST も無く、第1階層も無いとき。 */
        const val UNKNOWN_ARTIST = "不明なアーティスト"
    }
}
