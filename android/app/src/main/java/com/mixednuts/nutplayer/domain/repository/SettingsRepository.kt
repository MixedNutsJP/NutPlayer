package com.mixednuts.nutplayer.domain.repository

import kotlinx.coroutines.flow.Flow

/**
 * UI へ渡す設定。
 *
 * トークン本体は載せず、有無だけを [hasAuthToken] で示す。秘匿値を UI 層へ
 * 流さないため（docs/03-detailed-design.md §3.6）。
 */
data class AppSettings(
    val serverBaseUrl: String,
    val hasAuthToken: Boolean,
    val audioCacheLimitBytes: Long,
    val cellularStreamingEnabled: Boolean,
    val lastSyncedAt: String?,
) {
    val isServerConfigured: Boolean
        get() = serverBaseUrl.isNotBlank()

    companion object {
        const val DEFAULT_AUDIO_CACHE_LIMIT_BYTES: Long = 2L * 1024 * 1024 * 1024

        /**
         * ServerSetup 画面の初期表示に使う候補。既定値ではない
         * （未設定であることは [isServerConfigured] で判定する）。
         */
        const val SUGGESTED_SERVER_BASE_URL: String = "https://<公開ドメイン>"

        val Empty: AppSettings = AppSettings(
            serverBaseUrl = "",
            hasAuthToken = false,
            audioCacheLimitBytes = DEFAULT_AUDIO_CACHE_LIMIT_BYTES,
            cellularStreamingEnabled = true,
            lastSyncedAt = null,
        )
    }
}

interface SettingsRepository {

    fun observeSettings(): Flow<AppSettings>

    suspend fun updateServerBaseUrl(url: String)

    suspend fun updateAudioCacheLimitBytes(bytes: Long)

    suspend fun updateCellularStreamingEnabled(enabled: Boolean)
}
