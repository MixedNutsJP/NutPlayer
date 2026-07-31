package com.mixednuts.nutplayer.di

import com.mixednuts.nutplayer.data.fake.FakeAuthRepository
import com.mixednuts.nutplayer.data.fake.FakeLibraryRepository
import com.mixednuts.nutplayer.data.repository.AudioEffectRepositoryImpl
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
 * 開発用の束ね。サーバ API 完成までライブラリと認証をフェイクで代替する
 * （docs/adr/0007）。設定とエフェクト設定は端末内で完結するため本番実装のまま。
 *
 * 実 API 完成後は、この2行を本番実装へ差し替えるだけで実接続になる。
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindLibraryRepository(impl: FakeLibraryRepository): LibraryRepository

    @Binds
    @Singleton
    abstract fun bindAuthRepository(impl: FakeAuthRepository): AuthRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindAudioEffectRepository(
        impl: AudioEffectRepositoryImpl,
    ): AudioEffectRepository
}
