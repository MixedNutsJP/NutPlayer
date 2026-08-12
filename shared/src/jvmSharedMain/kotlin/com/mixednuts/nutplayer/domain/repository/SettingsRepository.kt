package com.mixednuts.nutplayer.domain.repository

import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.model.StreamQualityPreference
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
    /** 接続種別ごとのストリーム音質（→ docs/adr/0025）。 */
    val streamQuality: StreamQualityPreference,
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
            streamQuality = StreamQualityPreference.Default,
        )
    }
}

interface SettingsRepository {

    fun observeSettings(): Flow<AppSettings>

    suspend fun updateServerBaseUrl(url: String)

    suspend fun updateAudioCacheLimitBytes(bytes: Long)

    suspend fun updateCellularStreamingEnabled(enabled: Boolean)

    /** 非従量（Wi-Fi 等）で使う音質。 */
    suspend fun updateStreamQualityOnUnmetered(quality: StreamQuality)

    /** 従量（モバイル等）で使う音質。 */
    suspend fun updateStreamQualityOnMetered(quality: StreamQuality)
}
