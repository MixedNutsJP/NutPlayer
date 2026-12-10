package com.mixednuts.nutplayer.data.preference

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.mixednuts.nutplayer.domain.auth.SessionStore
import com.mixednuts.nutplayer.domain.library.LibrarySource
import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.model.StreamQualityPreference
import com.mixednuts.nutplayer.domain.network.ServerUrlProvider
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
) : ServerUrlProvider {

    fun observe(): Flow<AppSettings> = dataStore.data.map { preferences ->
        AppSettings(
            serverBaseUrl = preferences[KEY_SERVER_BASE_URL].orEmpty(),
            hasAuthToken = sessionStore.hasSession(),
            audioCacheLimitBytes = preferences[KEY_AUDIO_CACHE_LIMIT]
                ?: AppSettings.DEFAULT_AUDIO_CACHE_LIMIT_BYTES,
            cellularStreamingEnabled = preferences[KEY_CELLULAR_STREAMING] ?: true,
            streamQuality = StreamQualityPreference(
                onUnmetered = StreamQuality.ofNameOr(
                    preferences[KEY_QUALITY_UNMETERED],
                    StreamQualityPreference.Default.onUnmetered,
                ),
                onMetered = StreamQuality.ofNameOr(
                    preferences[KEY_QUALITY_METERED],
                    StreamQualityPreference.Default.onMetered,
                ),
            ),
        )
    }

    /**
     * ライブラリの出所（docs/adr/0076 決定7）。
     *
     * **まだ選んでいなければ null。** 既定でどちらにも寄せない
     * （docs/adr/0070 決定5）。サーバを持たない人をログイン画面で詰まらせない。
     */
    fun observeLibrarySource(): Flow<LibrarySource?> = dataStore.data.map(::sourceOf)

    suspend fun readLibrarySource(): LibrarySource? = sourceOf(dataStore.data.first())

    /**
     * 出所を覚える。
     *
     * **オフラインの根（SAF の tree URI）も一緒に持つ。**
     * 根が空のオフラインは「選んだが場所は未指定」で、
     * そのまま歩かせない（`LibrarySource.Offline.isConfigured`）。
     */
    suspend fun setLibrarySource(source: LibrarySource) {
        dataStore.edit { preferences ->
            when (source) {
                LibrarySource.Online -> preferences[KEY_LIBRARY_SOURCE] = SOURCE_ONLINE
                is LibrarySource.Offline -> {
                    preferences[KEY_LIBRARY_SOURCE] = SOURCE_OFFLINE
                    preferences[KEY_OFFLINE_ROOT] = source.root
                }
            }
        }
    }

    private fun sourceOf(preferences: Preferences): LibrarySource? =
        when (preferences[KEY_LIBRARY_SOURCE]) {
            SOURCE_ONLINE -> LibrarySource.Online
            SOURCE_OFFLINE -> LibrarySource.Offline(preferences[KEY_OFFLINE_ROOT].orEmpty())
            else -> null
        }

    override suspend fun readServerBaseUrl(): String =
        dataStore.data.first()[KEY_SERVER_BASE_URL].orEmpty()

    suspend fun setServerBaseUrl(url: String) {
        dataStore.edit { it[KEY_SERVER_BASE_URL] = url.trimEnd('/') }
    }

    suspend fun setAudioCacheLimitBytes(bytes: Long) {
        dataStore.edit { it[KEY_AUDIO_CACHE_LIMIT] = bytes }
    }

    suspend fun setCellularStreamingEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_CELLULAR_STREAMING] = enabled }
    }

    suspend fun setStreamQualityOnUnmetered(quality: StreamQuality) {
        dataStore.edit { it[KEY_QUALITY_UNMETERED] = quality.name }
    }

    suspend fun setStreamQualityOnMetered(quality: StreamQuality) {
        dataStore.edit { it[KEY_QUALITY_METERED] = quality.name }
    }

    private companion object {
        val KEY_SERVER_BASE_URL = stringPreferencesKey("server_base_url")
        val KEY_LIBRARY_SOURCE = stringPreferencesKey("library_source")

        /** SAF の tree URI。**パスではない**（docs/adr/0076 決定1）。 */
        val KEY_OFFLINE_ROOT = stringPreferencesKey("offline_root")

        /** 保存する値。**Windows 版と同じ綴り**にしてある。 */
        const val SOURCE_ONLINE = "online"
        const val SOURCE_OFFLINE = "offline"
        val KEY_AUDIO_CACHE_LIMIT = longPreferencesKey("audio_cache_limit_bytes")
        val KEY_CELLULAR_STREAMING = booleanPreferencesKey("cellular_streaming_enabled")

        /**
         * 音質は**列挙名**で保存する。序数だと宣言順を変えたときに黙って別の音質になる
         * （`PlaybackModeDataStore` と同じ流儀）。
         */
        val KEY_QUALITY_UNMETERED = stringPreferencesKey("stream_quality_unmetered")
        val KEY_QUALITY_METERED = stringPreferencesKey("stream_quality_metered")
    }
}
