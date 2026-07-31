package com.mixednuts.nutplayer.di

import com.mixednuts.nutplayer.data.repository.AudioEffectRepositoryImpl
import com.mixednuts.nutplayer.data.repository.AuthRepositoryImpl
import com.mixednuts.nutplayer.data.repository.LibraryRepositoryImpl
import com.mixednuts.nutplayer.data.repository.SettingsRepositoryImpl
import com.mixednuts.nutplayer.domain.repository.AudioEffectRepository
import com.mixednuts.nutplayer.domain.repository.AuthRepository
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.repository.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * 本番の束ね。デバッグ版は src/debug 側の同名モジュールがフェイクを bind する
 * （docs/adr/0007）。
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindLibraryRepository(impl: LibraryRepositoryImpl): LibraryRepository

    @Binds
    @Singleton
    abstract fun bindAuthRepository(impl: AuthRepositoryImpl): AuthRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindAudioEffectRepository(
        impl: AudioEffectRepositoryImpl,
    ): AudioEffectRepository
}
