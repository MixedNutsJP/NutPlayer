package com.mixednuts.nutplayer.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `GET /api/v1/sync` および `GET /api/v1/tracks/{id}` の要素。
 *
 * nullable なフィールドには既定値を与え、サーバがフィールドを増やしても
 * クライアントが落ちないようにする（Json の ignoreUnknownKeys と併用）。
 */
@Serializable
data class TrackDto(
    @SerialName("id") val id: Long,
    @SerialName("title") val title: String,
    @SerialName("artist") val artist: String? = null,
    @SerialName("album_id") val albumId: String,
    @SerialName("album") val album: String,
    @SerialName("album_artist") val albumArtist: String,
    @SerialName("series") val series: String,
    /**
     * 音源ルートからの相対パス。`ラブライブ/μ's/アルバム/曲.flac` の形
     * （docs/04-api-design.md）。
     *
     * 既定値を `null` にしてあるのは、**サーバが未対応の版でも落ちないため**。
     * 契約上は必須だが、DTO で強制すると古いサーバに繋いだ瞬間に復号が失敗する。
     */
    @SerialName("rel_path") val relativePath: String? = null,
    @SerialName("disc_no") val discNumber: Int? = null,
    @SerialName("track_no") val trackNumber: Int? = null,
    @SerialName("year") val year: Int? = null,
    @SerialName("duration") val durationSeconds: Double,
    @SerialName("codec") val codec: String,
    @SerialName("sample_rate") val sampleRateHz: Int,
    @SerialName("bit_depth") val bitDepth: Int? = null,
    @SerialName("channels") val channels: Int = 2,
    @SerialName("bitrate") val bitrateKbps: Int? = null,
    @SerialName("has_art") val hasArtwork: Boolean = false,
)

@Serializable
data class SyncResponseDto(
    /** 次回の同期で since に渡す値。 */
    @SerialName("server_time") val serverTime: String,
    @SerialName("has_more") val hasMore: Boolean = false,
    /** 同一同期内のページ送り用カーソル。has_more が true のとき非 null。 */
    @SerialName("next_since") val nextSince: String? = null,
    @SerialName("deleted_ids") val deletedIds: List<Long> = emptyList(),
    @SerialName("tracks") val tracks: List<TrackDto> = emptyList(),
)
