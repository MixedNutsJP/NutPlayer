package com.mixednuts.nutplayer.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * ログイン要求。
 *
 * この型はログ出力の対象にしないこと。OkHttp の HttpLoggingInterceptor は
 * `/auth/` 配下を除外するか Level.BASIC に留める（docs/05-data-model.md §4）。
 */
@Serializable
data class LoginRequestDto(
    @SerialName("username") val username: String,
    @SerialName("password") val password: String,
    @SerialName("device_name") val deviceName: String,
)

@Serializable
data class LoginResponseDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresInSeconds: Long,
    @SerialName("user") val user: UserDto,
)

@Serializable
data class RefreshRequestDto(
    @SerialName("refresh_token") val refreshToken: String,
)

@Serializable
data class RefreshResponseDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresInSeconds: Long,
)

@Serializable
data class UserDto(
    @SerialName("id") val id: Long,
    @SerialName("username") val username: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("permissions") val permissions: List<String> = emptyList(),
)

/** エラー応答。docs/04-api-design.md §3。 */
@Serializable
data class ErrorEnvelopeDto(
    @SerialName("error") val error: ErrorBodyDto,
)

@Serializable
data class ErrorBodyDto(
    @SerialName("code") val code: String,
    @SerialName("message") val message: String = "",
)
