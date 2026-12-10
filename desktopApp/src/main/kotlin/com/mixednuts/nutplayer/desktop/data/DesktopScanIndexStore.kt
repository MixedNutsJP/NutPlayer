package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.model.AudioQuality
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.local.ScanIndexStore
import com.mixednuts.nutplayer.local.ScannedTrack
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * スキャンの索引を JSON に持つ（docs/adr/0070 決定9）。
 *
 * 置き場は `%LOCALAPPDATA%\NutPlayer\scan-index.json`。
 *
 * ## 捨ててよいもの
 *
 * プレイリスト（`PlaylistStore`）とは**扱いが逆**。
 * あちらはサーバに複製が無く捨てたら戻らないので壊れていても退避するが、
 * **こちらは全件読み直せば同じ結果になる。** 読めなければ黙って捨てる。
 *
 * ## 速くするためのものなので、遅くしない
 *
 * 1,946 曲で約 1MB。読み書きは起動と同期のときだけで、
 * **実測では索引ありの走査が 2.4 秒**（SMB 越し）なので、
 * この読み書きが支配的になることはない。
 */
class DesktopScanIndexStore(private val storage: FileStore = DesktopStorage) : ScanIndexStore {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /**
     * 前回の索引。**ルートが違えば空を返す**（docs/adr/0070 決定9）。
     *
     * 相対パスはルートからの相対なので、ルートが変われば
     * **同じ相対パスが別の曲を指す。** 使い回すと別の曲のタグが付く。
     */
    override fun read(root: String): List<ScannedTrack> {
        val raw = storage.read(FILE_NAME) ?: return emptyList()

        val stored = runCatching { json.decodeFromString<StoredScanIndex>(raw) }.getOrNull()
            ?: return emptyList()

        if (stored.version != StoredScanIndex.CURRENT_VERSION) return emptyList()
        if (stored.root != root) return emptyList()

        return stored.entries.mapNotNull { runCatching(it::toDomain).getOrNull() }
    }

    /** **失敗しても投げない。** 次回また読み直すだけ。 */
    override fun write(root: String, tracks: List<ScannedTrack>) {
        runCatching {
            val stored = StoredScanIndex(root = root, entries = tracks.map(StoredScannedTrack::of))
            storage.write(FILE_NAME, json.encodeToString(StoredScanIndex.serializer(), stored))
        }
    }

    private companion object {
        const val FILE_NAME = "scan-index.json"
    }
}

/**
 * 索引の保存形。
 *
 * **domain の型をそのまま直列化しない**（`StoredPlaylists` と同じ考え方）。
 * `Track` の形が変わるたびに保存値が読めなくなるのを避ける。
 */
@Serializable
data class StoredScanIndex(
    val version: Int = CURRENT_VERSION,
    /** どのルートを歩いた結果か。**違えば使わない。** */
    val root: String = "",
    val entries: List<StoredScannedTrack> = emptyList(),
) {
    companion object {

        /** **上げるのは読み方を変えたときだけ。** 中身を足すだけなら上げない。 */
        const val CURRENT_VERSION = 1
    }
}

@Serializable
data class StoredScannedTrack(
    val relativePath: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val trackId: Long,
    val title: String,
    val artist: String,
    val albumId: String,
    val albumTitle: String,
    val albumArtist: String,
    val series: String,
    val discNumber: Int? = null,
    val trackNumber: Int? = null,
    val durationSeconds: Double = 0.0,
    /** `AudioCodec` の名前。**未知なら UNKNOWN へ落とす。** */
    val codec: String = AudioCodec.UNKNOWN.name,
    val sampleRateHz: Int = 0,
    val bitDepth: Int? = null,
    val channels: Int = 2,
    val bitrateKbps: Int? = null,
    val hasArtwork: Boolean = false,
) {
    fun toDomain(): ScannedTrack = ScannedTrack(
        relativePath = relativePath,
        sizeBytes = sizeBytes,
        lastModifiedMillis = lastModifiedMillis,
        track = Track(
            id = TrackId(trackId),
            title = title,
            artist = artist,
            albumId = AlbumId(albumId),
            albumTitle = albumTitle,
            albumArtist = ArtistName(albumArtist),
            series = series,
            relativePath = relativePath,
            discNumber = discNumber,
            trackNumber = trackNumber,
            durationSeconds = durationSeconds,
            quality = AudioQuality(
                codec = AudioCodec.entries.firstOrNull { it.name == codec } ?: AudioCodec.UNKNOWN,
                sampleRateHz = sampleRateHz,
                bitDepth = bitDepth,
                channels = channels,
                bitrateKbps = bitrateKbps,
            ),
            hasArtwork = hasArtwork,
        ),
    )

    companion object {

        fun of(scanned: ScannedTrack): StoredScannedTrack {
            val track = scanned.track
            return StoredScannedTrack(
                relativePath = scanned.relativePath,
                sizeBytes = scanned.sizeBytes,
                lastModifiedMillis = scanned.lastModifiedMillis,
                trackId = track.id.value,
                title = track.title,
                artist = track.artist,
                albumId = track.albumId.value,
                albumTitle = track.albumTitle,
                albumArtist = track.albumArtist.value,
                series = track.series,
                discNumber = track.discNumber,
                trackNumber = track.trackNumber,
                durationSeconds = track.durationSeconds,
                codec = track.quality.codec.name,
                sampleRateHz = track.quality.sampleRateHz,
                bitDepth = track.quality.bitDepth,
                channels = track.quality.channels,
                bitrateKbps = track.quality.bitrateKbps,
                hasArtwork = track.hasArtwork,
            )
        }
    }
}
