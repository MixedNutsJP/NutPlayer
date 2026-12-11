package com.mixednuts.nutplayer.local

import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.model.AudioQuality
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.tag.AudioFileRef
import com.mixednuts.nutplayer.domain.tag.TagReader
import com.mixednuts.nutplayer.domain.tag.TrackTags
import com.mixednuts.nutplayer.tag.FlacTagReader
import com.mixednuts.nutplayer.tag.Mp3TagReader
import com.mixednuts.nutplayer.tag.WavTagReader

/**
 * 外から開かれた1曲（docs/adr/0079 決定1）。
 *
 * **ライブラリには入らない。** 一覧（アーティスト / アルバム / フォルダ /
 * プレイリスト）のどこにも出さず、**再生画面と再生バーにだけ**出る。
 * これで既存ツリーへの影響が構造的にゼロになる（決定3）。
 *
 * **1曲しか持たない。** 次に開かれたら置き換わり、アプリを終われば消える
 * （どこにも書かない）。
 */
data class OneOffTrack(
    val track: Track,
    /**
     * 開く手（docs/adr/0079 決定4）。
     *
     * | | |
     * |---|---|
     * | Windows | 絶対パス |
     * | Android | `content://…` |
     *
     * **[Track] には持たせない。** あれは domain の型で、置き場の事情を
     * 持ち込まない（docs/adr/0076 決定4 と同じ理由）。
     */
    val location: String,
)

/**
 * 1ファイルから [Track] を1つ作る（docs/adr/0079 決定1・5）。
 *
 * **走査を通さない。** [LocalLibraryScanner] は索引と突き合わせて
 * 置き場全体を舐めるものだが、こちらは**渡された1件だけ**を読む。
 *
 * 埋め方は走査と揃えてある（タグ → ファイル名）。
 * **違うのはフォルダ構成から埋められないこと** — 単発には根が無いので、
 * `series` を当てる材料も「1つ上のフォルダ名」を取る手立ても無い。
 */
class OneOffTrackFactory(
    private val readers: List<TagReader> = listOf(FlacTagReader(), Mp3TagReader(), WavTagReader()),
) {
    private val readerByExtension: Map<String, TagReader> =
        readers.flatMap { reader -> reader.extensions.map { it to reader } }.toMap()

    /**
     * 作る。**読めなくても null を返さない。**
     *
     * タグが無い形式（`.m4a` など）でも曲名をファイル名から埋めて返す。
     * **鳴らせるかの判定はここでしない** — platform ごとに違うので、
     * 呼ぶ側が断る（docs/adr/0079 決定9・docs/adr/0070 決定10）。
     *
     * [location] は [OneOffTrack.location] になる値。**id の素でもある**ので、
     * 同じファイルを2回開けば同じ id になる（決定5）。
     */
    fun create(file: AudioFileRef, location: String): OneOffTrack {
        val extension = file.fileName.substringAfterLast('.', "").lowercase()
        val tags = readerByExtension[extension]?.read(file)
            ?: TrackTags.empty(AudioCodec.fromExtension(extension))

        val fileNameWithoutExtension = file.fileName.substringBeforeLast('.')

        /*
         * **タグ → ファイル名** の順で埋める。
         *
         * 走査はここでフォルダ構成も当てにするが（`series` と、タグに
         * アルバム名が無いときの「1つ上のフォルダ名」）、
         * **単発には根が無いのでその材料が無い。**
         *
         * ALBUMARTIST を空にしない。空だと画面に無題のアーティストが出る
         * （docs/adr/0003 の集約キー）。
         */
        val albumArtist = ArtistName(
            tags.albumArtist?.takeIf { it.isNotBlank() }
                ?: tags.artist?.takeIf { it.isNotBlank() }
                ?: UNKNOWN_ARTIST,
        )
        val albumTitle = tags.album?.takeIf { it.isNotBlank() } ?: UNKNOWN_ALBUM

        val track = Track(
            // **id の素は開く手**（決定5）。相対パスが無いのでこれを使う。
            id = LocalIds.trackId(location),
            title = tags.title?.takeIf { it.isNotBlank() } ?: fileNameWithoutExtension,
            artist = tags.artist?.takeIf { it.isNotBlank() } ?: albumArtist.value,
            albumId = LocalIds.albumId(albumArtist, albumTitle),
            albumTitle = albumTitle,
            albumArtist = albumArtist,
            series = "",
            /*
             * **相対パスを持たせない。**
             *
             * 根が無いので意味のある値を入れられない。ここに絶対パスを
             * 入れると、`OfflineAudioSourceFactory` や `LocalTrackUris` が
             * **根の下だと思って解決しに行って失敗する**（決定4）。
             */
            relativePath = null,
            discNumber = tags.discNumber,
            trackNumber = tags.trackNumber,
            durationSeconds = tags.durationSeconds ?: 0.0,
            quality = AudioQuality(
                codec = tags.codec,
                sampleRateHz = tags.sampleRateHz ?: 0,
                bitDepth = tags.bitDepth,
                channels = tags.channels ?: 2,
                bitrateKbps = tags.bitrateKbps,
            ),
            hasArtwork = tags.picture != null,
        )

        return OneOffTrack(track = track, location = location)
    }

    companion object {

        /** ALBUMARTIST も ARTIST も無いとき。走査と同じ文言。 */
        const val UNKNOWN_ARTIST = LocalLibraryScanner.UNKNOWN_ARTIST

        /**
         * ALBUM が無いとき。
         *
         * **走査は「1つ上のフォルダ名」で当てるが、単発にはそれが無い。**
         * 空にすると画面のアルバム名が消えるので、分かる文言を置く。
         */
        const val UNKNOWN_ALBUM = "不明なアルバム"
    }
}
