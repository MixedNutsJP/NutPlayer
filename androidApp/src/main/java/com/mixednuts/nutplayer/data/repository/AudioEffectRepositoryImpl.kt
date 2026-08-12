package com.mixednuts.nutplayer.data.repository

import com.mixednuts.nutplayer.data.preference.AudioEffectDataStore
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.repository.AudioEffectRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AudioEffectRepositoryImpl @Inject constructor(
    private val dataStore: AudioEffectDataStore,
) : AudioEffectRepository {

    override fun observeSettings(): Flow<EffectSettings> = dataStore.observe()

    override suspend fun update(settings: EffectSettings) = dataStore.update(settings)
}
