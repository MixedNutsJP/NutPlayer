package com.mixednuts.nutplayer.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `GET /api/v1/app/latest` の応答（docs/04-api-design.md §7）。 */
@Serializable
data class AppReleaseDto(
    @SerialName("version_code") val versionCode: Int,
    @SerialName("version_name") val versionName: String,
    // 任意項目。サーバが省いても落ちないよう既定値を持たせる。
    @SerialName("notes") val notes: String? = null,
    @SerialName("sha256") val sha256: String? = null,
    @SerialName("size_bytes") val sizeBytes: Long? = null,
)
