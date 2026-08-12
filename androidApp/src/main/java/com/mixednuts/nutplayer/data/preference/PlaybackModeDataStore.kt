package com.mixednuts.nutplayer.data.preference

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.mixednuts.nutplayer.domain.playback.PlaybackMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 再生モードの永続化（docs/05-data-model.md §7）。
 *
 * **列挙名を保存する。** 序数だと宣言順を変えたときに黙って別のモードになる。
 * 未知の名前は既定へ落とす（[PlaybackMode.ofNameOrDefault]）。
 *
 * `EffectSettings` のような JSON 1キー方式は採らない。値が1つしかなく、
 * スキーマ版を持つ必要がない。
 */
@Singleton
class PlaybackModeDataStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {

    fun observe(): Flow<PlaybackMode> = dataStore.data.map { preferences ->
        PlaybackMode.ofNameOrDefault(preferences[KEY_MODE])
    }

    suspend fun save(mode: PlaybackMode) {
        dataStore.edit { it[KEY_MODE] = mode.name }
    }

    private companion object {
        val KEY_MODE = stringPreferencesKey("playback_mode")
    }
}
