package com.mixednuts.nutplayer.di

import com.mixednuts.nutplayer.data.repository.AndroidAppUpdateRepository
import com.mixednuts.nutplayer.data.repository.AudioEffectRepositoryImpl
import com.mixednuts.nutplayer.repository.AuthRepositoryImpl
import com.mixednuts.nutplayer.data.repository.LibraryRepositoryImpl
import com.mixednuts.nutplayer.data.file.AndroidDocumentGateway
import com.mixednuts.nutplayer.data.network.AndroidNetworkStateProvider
import com.mixednuts.nutplayer.data.repository.PlaybackModeRepositoryImpl
import com.mixednuts.nutplayer.data.repository.PlaylistRepositoryImpl
import com.mixednuts.nutplayer.data.repository.SettingsRepositoryImpl
import com.mixednuts.nutplayer.domain.repository.AppUpdateRepository
import com.mixednuts.nutplayer.domain.repository.AudioEffectRepository
import com.mixednuts.nutplayer.domain.repository.AuthRepository
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.file.DocumentGateway
import com.mixednuts.nutplayer.domain.network.NetworkStateProvider
import com.mixednuts.nutplayer.domain.repository.PlaybackModeRepository
import com.mixednuts.nutplayer.domain.repository.PlaylistRepository
import com.mixednuts.nutplayer.domain.repository.SettingsRepository
import com.mixednuts.nutplayer.domain.time.Clock
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * リポジトリの束ね。
 *
 * M3 までは debug / release でソースセットを分け、debug 側がフェイクを bind していた
 * （docs/adr/0007）。実 API が稼働したためビルド種別に依らず実装へ束ね、
 * 差異を無くしている。「デバッグでは動くがリリースで落ちる」経路を残さないため。
 *
 * フェイクは削除せず src/test から使う。端末もサーバも要らないユースケース試験に要る。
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

    @Binds
    @Singleton
    abstract fun bindPlaylistRepository(impl: PlaylistRepositoryImpl): PlaylistRepository

    @Binds
    @Singleton
    abstract fun bindPlaybackModeRepository(
        impl: PlaybackModeRepositoryImpl,
    ): PlaybackModeRepository

    /** 更新は GitHub Releases から取る（docs/adr/0075 決定5）。 */
    @Binds
    @Singleton
    abstract fun bindAppUpdateRepository(
        impl: AndroidAppUpdateRepository,
    ): AppUpdateRepository

    @Binds
    @Singleton
    abstract fun bindDocumentGateway(impl: AndroidDocumentGateway): DocumentGateway

    @Binds
    @Singleton
    abstract fun bindNetworkStateProvider(
        impl: AndroidNetworkStateProvider,
    ): NetworkStateProvider

    companion object {
        /** テストでは固定時刻の実装に差し替える（[Clock] の KDoc）。 */
        @Provides
        @Singleton
        fun provideClock(): Clock = Clock { System.currentTimeMillis() }
    }
}
