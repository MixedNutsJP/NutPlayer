package com.mixednuts.nutplayer.data.preference

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.mixednuts.nutplayer.data.preference.model.AudioEffectConfigPayload
import com.mixednuts.nutplayer.data.preference.model.toDomain
import com.mixednuts.nutplayer.data.preference.model.toPayload
import com.mixednuts.nutplayer.domain.audio.AudioEffectConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * EQ / FX 設定の永続化。
 *
 * バンド数が可変でエフェクト種別も増えるため、Preferences のキーを効果ごとに切らず
 * JSON 文字列として1キーに格納する（docs/05-data-model.md §7）。
 */
@Singleton
class AudioEffectDataStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val json: Json,
) {

    fun observe(): Flow<AudioEffectConfig> = dataStore.data.map { preferences ->
        val raw = preferences[KEY_CONFIG] ?: return@map AudioEffectConfig.Disabled
        decode(raw)
    }

    suspend fun update(config: AudioEffectConfig) {
        val encoded = json.encodeToString(
            AudioEffectConfigPayload.serializer(),
            config.toPayload(),
        )
        dataStore.edit { it[KEY_CONFIG] = encoded }
    }

    private fun decode(raw: String): AudioEffectConfig = runCatching {
        json.decodeFromString(AudioEffectConfigPayload.serializer(), raw).toDomain()
    }.getOrElse {
        // 壊れた設定で再生設定を巻き添えにしない。既定に戻す。
        AudioEffectConfig.Disabled
    }

    private companion object {
        val KEY_CONFIG = stringPreferencesKey("audio_effect_config")
    }
}
