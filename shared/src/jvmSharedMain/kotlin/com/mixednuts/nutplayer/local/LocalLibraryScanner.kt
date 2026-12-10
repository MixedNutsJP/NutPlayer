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
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension

/**
 * 手元のフォルダを歩いて [Track] を作る（docs/adr/0070）。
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
 * ## タグが無くても諦めない
 *
 * 読み手を持たない形式（`.m4a` など）や、タグが空のファイルでも
 * **一覧には出す**（docs/adr/0070 決定10）。
 * 欠けた値は**フォルダ構成から埋める。** 黙って外すと
 * 「取り込めていない」と「対応していない」が区別できなくなる。
 */
class LocalLibraryScanner(
    private val readers: List<TagReader> = listOf(FlacTagReader(), Mp3TagReader(), WavTagReader()),
    /**
     * 一覧に出す拡張子。**読み手を持たないものも含む**（決定10）。
     *
     * ここに無いものは音源ではないとみなして飛ばす（画像・歌詞・`.cue` など）。
     */
    private val audioExtensions: Set<String> = DEFAULT_EXTENSIONS,
) {
    private val readerByExtension: Map<String, TagReader> =
        readers.flatMap { reader -> reader.extensions.map { it to reader } }.toMap()

    /**
     * [root] の下を歩く。**読めないファイルは飛ばし、投げない。**
     *
     * **[previous] と一致したファイルはタグを読み直さない**（docs/adr/0070 決定9）。
     * 歩くのは毎回なので、足された・消えたファイルはその場で分かる。
     *
     * 返りの順序は決めない（並べるのは `InMemoryLibrary` の仕事）。
     */
    fun scan(root: Path, previous: List<ScannedTrack> = emptyList()): List<ScannedTrack> {
        if (!Files.isDirectory(root)) return emptyList()

        val known = previous.associateBy { it.relativePath }
        val found = mutableListOf<ScannedTrack>()

        /*
         * **`Files.walk` ではなく `walkFileTree` を使う**（2026-12-10 実測）。
         *
         * `walk` は `Path` しか渡してくれないので、大きさと更新時刻を取るのに
         * `readAttributes` を**もう一度**呼ぶことになる。歩く側は既に属性を
         * 取っているので、**同じ情報のために往復が2倍**になる。
         * SMB 越しではそこが支配的で、実測で効く。
         *
         * `visitFile` は歩く過程で得た属性をそのまま渡してくれる。
         */
        Files.walkFileTree(
            root,
            object : SimpleFileVisitor<Path>() {
                override fun visitFile(path: Path, attributes: BasicFileAttributes): FileVisitResult {
                    if (attributes.isRegularFile && path.extension.lowercase() in audioExtensions) {
                        runCatching { toScanned(root, path, attributes, known) }
                            .getOrNull()
                            ?.let(found::add)
                    }
                    return FileVisitResult.CONTINUE
                }

                /**
                 * **1つ読めなくても歩き続ける。**
                 * 権限の無いフォルダが1つあるだけで全部出ない、という状態を作らない。
                 */
                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult =
                    FileVisitResult.CONTINUE
            },
        )

        return found
    }

    /** 1ファイル。**前回と同じなら、タグを読まずに前回の値を返す。** */
    private fun toScanned(
        root: Path,
        path: Path,
        attributes: BasicFileAttributes,
        known: Map<String, ScannedTrack>,
    ): ScannedTrack {
        val relativePath = root.relativize(path).toString().replace('\\', '/')
        val sizeBytes = attributes.size()
        val lastModifiedMillis = attributes.lastModifiedTime().toMillis()

        known[relativePath]
            ?.takeIf { it.matches(sizeBytes, lastModifiedMillis) }
            ?.let { return it }

        return ScannedTrack(
            relativePath = relativePath,
            sizeBytes = sizeBytes,
            lastModifiedMillis = lastModifiedMillis,
            track = toTrack(root, path),
        )
    }

    private fun toTrack(root: Path, path: Path): Track {
        // **区切りを `/` に揃える。** id の素になるので、OS で変わってはいけない。
        val relativePath = root.relativize(path).toString().replace('\\', '/')
        val parts = relativePath.split('/')

        val extension = path.extension.lowercase()
        val tags = readerByExtension[extension]?.read(path)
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
            title = tags.title?.takeIf { it.isNotBlank() } ?: path.nameWithoutExtension,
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
         */
        val DEFAULT_EXTENSIONS: Set<String> = setOf("flac", "mp3", "wav", "wave", "m4a", "aac", "mp4")

        /** ALBUMARTIST も ARTIST も無く、第1階層も無いとき。 */
        const val UNKNOWN_ARTIST = "不明なアーティスト"
    }
}
