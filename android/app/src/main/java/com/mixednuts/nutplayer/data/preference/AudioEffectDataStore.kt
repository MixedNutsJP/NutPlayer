package com.mixednuts.nutplayer.data.preference

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.mixednuts.nutplayer.data.preference.model.EffectSettingsPayload
import com.mixednuts.nutplayer.data.preference.model.toDomain
import com.mixednuts.nutplayer.data.preference.model.toPayload
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * エフェクト設定の永続化。
 *
 * 効果ごとに Preferences のキーを切ると、種別が増えるたびにキーが増えて
 * 「どれが有効か」の判断が散らばる。JSON 文字列として1キーに格納する
 * （docs/05-data-model.md §7）。
 *
 * キーは v1 から据え置く。v1 は UI が無効で update を呼ぶ経路が存在せず、
 * 実データが1件も書かれていないため移行対象がない。
 */
@Singleton
class AudioEffectDataStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val json: Json,
) {

    fun observe(): Flow<EffectSettings> = dataStore.data.map { preferences ->
        val raw = preferences[KEY_SETTINGS] ?: return@map EffectSettings.Default
        decode(raw)
    }

    suspend fun update(settings: EffectSettings) {
        val encoded = json.encodeToString(
            EffectSettingsPayload.serializer(),
            settings.toPayload(),
        )
        dataStore.edit { it[KEY_SETTINGS] = encoded }
    }

    /**
     * 壊れた設定や旧スキーマで再生設定を巻き添えにしない。既定へ戻す。
     * 未知の VEFX 種別だけは全体を捨てず OFF に落とす（EffectSettingsPayload 参照）。
     */
    private fun decode(raw: String): EffectSettings = runCatching {
        val payload = json.decodeFromString(EffectSettingsPayload.serializer(), raw)
        if (payload.schema == EffectSettingsPayload.SCHEMA_VERSION) {
            payload.toDomain()
        } else {
            EffectSettings.Default
        }
    }.getOrElse { EffectSettings.Default }

    private companion object {
        val KEY_SETTINGS = stringPreferencesKey("audio_effect_config")
    }
}
