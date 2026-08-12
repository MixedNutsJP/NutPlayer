package com.mixednuts.nutplayer.data.repository

import com.mixednuts.nutplayer.data.preference.SettingsDataStore
import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.repository.AppSettings
import com.mixednuts.nutplayer.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val settingsDataStore: SettingsDataStore,
) : SettingsRepository {

    override fun observeSettings(): Flow<AppSettings> = settingsDataStore.observe()

    override suspend fun updateServerBaseUrl(url: String) =
        settingsDataStore.setServerBaseUrl(url)

    override suspend fun updateAudioCacheLimitBytes(bytes: Long) =
        settingsDataStore.setAudioCacheLimitBytes(bytes)

    override suspend fun updateCellularStreamingEnabled(enabled: Boolean) =
        settingsDataStore.setCellularStreamingEnabled(enabled)

    override suspend fun updateStreamQualityOnUnmetered(quality: StreamQuality) =
        settingsDataStore.setStreamQualityOnUnmetered(quality)

    override suspend fun updateStreamQualityOnMetered(quality: StreamQuality) =
        settingsDataStore.setStreamQualityOnMetered(quality)
}
