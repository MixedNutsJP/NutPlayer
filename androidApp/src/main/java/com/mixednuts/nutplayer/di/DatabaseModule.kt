package com.mixednuts.nutplayer.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.mixednuts.nutplayer.data.local.NutPlayerDatabase
import com.mixednuts.nutplayer.data.local.dao.SyncStateDao
import com.mixednuts.nutplayer.data.local.dao.TrackDao
import com.mixednuts.nutplayer.data.local.user.UserDatabase
import com.mixednuts.nutplayer.data.local.user.dao.PlaylistDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    private const val PREFERENCES_NAME = "nutplayer_settings"

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): NutPlayerDatabase =
        Room.databaseBuilder(context, NutPlayerDatabase::class.java, NutPlayerDatabase.NAME)
            // 中身は sync で再取得できるキャッシュに過ぎないため、破壊的移行を許容する。
            // 同期カーソルも同じ DB にあるので、一緒に消えて全件同期に戻る（docs/adr/0016）。
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    @Singleton
    fun provideTrackDao(database: NutPlayerDatabase): TrackDao = database.trackDao()

    @Provides
    @Singleton
    fun provideSyncStateDao(database: NutPlayerDatabase): SyncStateDao = database.syncStateDao()

    /**
     * ユーザーデータ。**`fallbackToDestructiveMigration()` を付けない。**
     *
     * プレイリストはサーバに複製が無く、消えたら復元できない（docs/adr/0016）。
     * スキーマを変えるときは `Migration` を明示的に書くこと。
     */
    @Provides
    @Singleton
    fun provideUserDatabase(@ApplicationContext context: Context): UserDatabase =
        Room.databaseBuilder(context, UserDatabase::class.java, UserDatabase.NAME).build()

    @Provides
    @Singleton
    fun providePlaylistDao(database: UserDatabase): PlaylistDao = database.playlistDao()

    @Provides
    @Singleton
    fun providePreferencesDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create {
        context.preferencesDataStoreFile(PREFERENCES_NAME)
    }
}
