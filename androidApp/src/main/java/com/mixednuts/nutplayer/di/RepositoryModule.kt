package com.mixednuts.nutplayer.di

import android.content.ContentResolver
import android.content.Context
import com.mixednuts.nutplayer.data.repository.AndroidAppUpdateRepository
import com.mixednuts.nutplayer.data.repository.AudioEffectRepositoryImpl
import com.mixednuts.nutplayer.repository.AuthRepositoryImpl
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
import com.mixednuts.nutplayer.data.local.AndroidLibrarySourceGateway
import com.mixednuts.nutplayer.openfile.OpenFilePlayback
import com.mixednuts.nutplayer.openfile.OpenFilePlayer
import com.mixednuts.nutplayer.data.local.OfflineLibrarySwitch
import com.mixednuts.nutplayer.domain.library.LibrarySourceGateway
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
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

    /*
     * [LibraryRepository] は **@Binds で直に差さない**（docs/adr/0076 決定7）。
     * 出所で中身が入れ替わるので、`OfflineLibrarySwitch` が持つ器を渡す。
     * 束縛は下の companion の @Provides。
     */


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

    /** 外から開かれた1曲を鳴らす口（docs/adr/0079）。 */
    @Binds
    @Singleton
    abstract fun bindOpenFilePlayback(impl: OpenFilePlayer): OpenFilePlayback

    /** 出所の読み書きと反映（docs/adr/0076 決定7）。 */
    @Binds
    @Singleton
    abstract fun bindLibrarySourceGateway(
        impl: AndroidLibrarySourceGateway,
    ): LibrarySourceGateway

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

        /**
         * 出所で入れ替わるライブラリ（docs/adr/0076 決定7）。
         *
         * **画面も使いどころもこの器を握る。** 出所を変えるたびに
         * 組み立て直すなら画面ごと作り直すことになる（docs/adr/0070 決定1）。
         */
        @Provides
        @Singleton
        fun provideLibraryRepository(switch: OfflineLibrarySwitch): LibraryRepository =
            switch.library

        /** SAF で音源を開くのに要る（docs/adr/0076 決定1）。 */
        @Provides
        @Singleton
        fun provideContentResolver(@ApplicationContext context: Context): ContentResolver =
            context.contentResolver
    }
}
