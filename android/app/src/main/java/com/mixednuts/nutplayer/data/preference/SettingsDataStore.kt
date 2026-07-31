package com.mixednuts.nutplayer.data.preference

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.mixednuts.nutplayer.domain.repository.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsDataStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val sessionStore: SessionStore,
) {

    fun observe(): Flow<AppSettings> = dataStore.data.map { preferences ->
        AppSettings(
            serverBaseUrl = preferences[KEY_SERVER_BASE_URL].orEmpty(),
            hasAuthToken = sessionStore.hasSession(),
            audioCacheLimitBytes = preferences[KEY_AUDIO_CACHE_LIMIT]
                ?: AppSettings.DEFAULT_AUDIO_CACHE_LIMIT_BYTES,
            cellularStreamingEnabled = preferences[KEY_CELLULAR_STREAMING] ?: true,
            lastSyncedAt = preferences[KEY_LAST_SYNCED_AT],
        )
    }

    suspend fun readServerBaseUrl(): String =
        dataStore.data.first()[KEY_SERVER_BASE_URL].orEmpty()

    suspend fun readLastSyncedAt(): String? =
        dataStore.data.first()[KEY_LAST_SYNCED_AT]

    suspend fun setServerBaseUrl(url: String) {
        dataStore.edit { it[KEY_SERVER_BASE_URL] = url.trimEnd('/') }
    }

    suspend fun setAudioCacheLimitBytes(bytes: Long) {
        dataStore.edit { it[KEY_AUDIO_CACHE_LIMIT] = bytes }
    }

    suspend fun setCellularStreamingEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_CELLULAR_STREAMING] = enabled }
    }

    /** サーバが返した server_time をそのまま保存する。端末時計は使わない。 */
    suspend fun setLastSyncedAt(value: String) {
        dataStore.edit { it[KEY_LAST_SYNCED_AT] = value }
    }

    suspend fun clearSyncState() {
        dataStore.edit { it.remove(KEY_LAST_SYNCED_AT) }
    }

    private companion object {
        val KEY_SERVER_BASE_URL = stringPreferencesKey("server_base_url")
        val KEY_AUDIO_CACHE_LIMIT = longPreferencesKey("audio_cache_limit_bytes")
        val KEY_CELLULAR_STREAMING = booleanPreferencesKey("cellular_streaming_enabled")
        val KEY_LAST_SYNCED_AT = stringPreferencesKey("last_synced_at")
    }
}
