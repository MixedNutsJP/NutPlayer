package com.mixednuts.nutplayer.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.openfile.OpenFileLocations
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Track を MediaItem へ変換する。
 *
 * MediaMetadata を埋めておくと、通知・ロック画面・Bluetooth 機器・Android Auto の
 * 表示がすべて揃う。ここを省くとファイル名が出るだけになる。
 *
 * ## 出所で宛先が変わる（docs/adr/0076 決定6）
 *
 * | | 音源 | ジャケット |
 * |---|---|---|
 * | オンライン | サーバの `/stream/{id}` | サーバの `/cover/{albumId}` |
 * | オフライン | **SAF の `content://`** | **埋め込み画像**（Media3 がメタデータから拾う） |
 * | 外から開かれた1曲 | 渡された `content://`（docs/adr/0079 決定4） | 同上 |
 *
 * **`setMimeType` は呼ばない**（docs/adr/0025 決定4）。
 * URL に拡張子が無いので元から中身で判別させており、
 * `content://` でもそのまま効く。
 */
@Singleton
class MediaItemFactory @Inject constructor(
    private val urlBuilder: StreamUrlBuilder,
    private val qualityResolver: StreamQualityResolver,
    /** オフラインのとき、曲の在りかを引く（docs/adr/0076 決定6）。 */
    private val localUris: LocalTrackUris,
    /**
     * 外から開かれた1曲の在りか（docs/adr/0079 決定4）。
     *
     * **`localUris` より先に見る。** あちらは根からの相対パスで組み直すので、
     * 後に回すと**根の下に無い単発を組み立てようとして失敗する。**
     */
    private val openFiles: OpenFileLocations,
) {
    suspend fun create(track: Track): MediaItem = create(track, qualityResolver.resolve())

    /**
     * **キュー全体で音質を1回だけ解決する**（docs/adr/0025 決定5）。
     *
     * 曲ごとに解決すると、投入中に回線が切り替わったときに
     * 「先頭は原音・末尾は mp3」という一貫しないキューができる。
     * 1,943曲ぶん DataStore を読み直さずに済むという実利もある。
     */
    suspend fun create(tracks: List<Track>): List<MediaItem> {
        val quality = qualityResolver.resolve()
        return tracks.map { create(it, quality) }
    }

    private suspend fun create(track: Track, quality: StreamQuality): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            // 曲ごとの実演者を表示する。集約キーの albumArtist とは別。
            .setArtist(track.artist.ifBlank { track.albumArtist.value })
            .setAlbumTitle(track.albumTitle)
            .setAlbumArtist(track.albumArtist.value)
            .setTrackNumber(track.trackNumber)
            .setDiscNumber(track.discNumber)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .apply {
                /*
                 * **オフラインではジャケットの URI を入れない**（docs/adr/0076 決定6）。
                 *
                 * サーバの `cover` は接続先が要る。手元のファイルは絵を
                 * **中に抱えている**ので、Media3 がメタデータから拾う。
                 * ここでサーバの URL を入れると、接続先が無いまま取りに行く。
                 */
                val isLocal = openFiles.locationOf(track.id.value) != null ||
                    localUris.uriOf(track) != null
                if (track.hasArtwork && !isLocal) {
                    setArtworkUri(android.net.Uri.parse(urlBuilder.cover(track.albumId)))
                }
            }
            .build()

        /*
         * **手元にあるならそれを鳴らす**（docs/adr/0076 決定6）。
         *
         * オフラインの曲は走査のときに `content://` を覚えてある。
         * 無ければオンラインの経路（サーバの URL）へ落ちる。
         */
        val uri = openFiles.locationOf(track.id.value)
            ?: localUris.uriOf(track)
            ?: urlBuilder.stream(track.id, quality)

        // setMimeType は**呼ばない**（docs/adr/0025 決定4）。variant 未生成の曲や
        // 原本が mp3 の曲では、middle を要求してもサーバが原音へフォールバックする。
        // quality からコーデックを決め打ちすると、そこで壊れる。
        // URL に拡張子が無いので、もともと Content-Type と中身での判別に任せている。
        return MediaItem.Builder()
            // MediaController 側で Track を引き当てるためのキー。
            .setMediaId(track.id.value.toString())
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()
    }
}
