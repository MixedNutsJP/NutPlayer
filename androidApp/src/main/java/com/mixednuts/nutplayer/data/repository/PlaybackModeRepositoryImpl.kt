package com.mixednuts.nutplayer.data.repository

import com.mixednuts.nutplayer.data.preference.PlaybackModeDataStore
import com.mixednuts.nutplayer.domain.playback.PlaybackMode
import com.mixednuts.nutplayer.domain.repository.PlaybackModeRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaybackModeRepositoryImpl @Inject constructor(
    private val dataStore: PlaybackModeDataStore,
) : PlaybackModeRepository {

    override fun observe(): Flow<PlaybackMode> = dataStore.observe()

    override suspend fun save(mode: PlaybackMode) = dataStore.save(mode)
}
