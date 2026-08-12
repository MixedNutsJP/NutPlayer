package com.mixednuts.nutplayer.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `GET /api/v1/app/latest` の応答（docs/04-api-design.md §7）。 */
@Serializable
data class AppReleaseDto(
    /**
     * どの配布物の版か（docs/adr/0054 決定5）。
     *
     * **要求した値と一致していなければ信じない。** `platform` を知らない
     * サーバはこの引数を黙って無視するので、Windows 版が APK の版情報を
     * 受け取りうる。応答が自分の素性を名乗れば取り違えようがない。
     *
     * 古いサーバは返さないので **null を許す**（Android 版はこの欄を見ない。
     * あちらは `platform` が存在しなかった頃から android しか配られていない）。
     */
    @SerialName("platform") val platform: String? = null,
    @SerialName("version_code") val versionCode: Int,
    @SerialName("version_name") val versionName: String,
    // 任意項目。サーバが省いても落ちないよう既定値を持たせる。
    @SerialName("notes") val notes: String? = null,
    @SerialName("sha256") val sha256: String? = null,
    @SerialName("size_bytes") val sizeBytes: Long? = null,
)
