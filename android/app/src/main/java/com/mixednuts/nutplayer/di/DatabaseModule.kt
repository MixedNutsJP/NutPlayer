package com.mixednuts.nutplayer.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.mixednuts.nutplayer.data.local.NutPlayerDatabase
import com.mixednuts.nutplayer.data.local.dao.TrackDao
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
            // 中身は sync で再取得できるキャッシュに過ぎないため、v1 では破壊的移行を許容する。
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    @Singleton
    fun provideTrackDao(database: NutPlayerDatabase): TrackDao = database.trackDao()

    @Provides
    @Singleton
    fun providePreferencesDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create {
        context.preferencesDataStoreFile(PREFERENCES_NAME)
    }
}
