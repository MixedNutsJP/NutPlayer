package com.mixednuts.nutplayer.data.repository

import com.mixednuts.nutplayer.data.preference.AudioEffectDataStore
import com.mixednuts.nutplayer.domain.audio.AudioEffectConfig
import com.mixednuts.nutplayer.domain.repository.AudioEffectRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/** v1 では保存と読み出しのみ。再生への反映は将来（docs/adr/0009）。 */
@Singleton
class AudioEffectRepositoryImpl @Inject constructor(
    private val dataStore: AudioEffectDataStore,
) : AudioEffectRepository {

    override fun observeConfig(): Flow<AudioEffectConfig> = dataStore.observe()

    override suspend fun update(config: AudioEffectConfig) = dataStore.update(config)
}
