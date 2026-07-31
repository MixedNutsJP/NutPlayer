package com.mixednuts.nutplayer.di

import android.content.Context
import android.os.Build
import com.mixednuts.nutplayer.data.preference.EncryptedSessionStore
import com.mixednuts.nutplayer.data.preference.SessionStore
import com.mixednuts.nutplayer.data.remote.api.AuthApi
import com.mixednuts.nutplayer.data.remote.authenticator.SessionLostNotifier
import com.mixednuts.nutplayer.data.repository.AuthRepositoryImpl
import com.mixednuts.nutplayer.domain.usecase.DeviceNameProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AuthBindsModule {

    @Binds
    @Singleton
    abstract fun bindSessionStore(impl: EncryptedSessionStore): SessionStore
}

@Module
@InstallIn(SingletonComponent::class)
object AuthModule {

    /** 認証を付けないクライアントで組み立てる。理由は [NoAuth] を参照。 */
    @Provides
    @Singleton
    fun provideAuthApi(@NoAuth retrofit: Retrofit): AuthApi =
        retrofit.create(AuthApi::class.java)

    /**
     * TokenAuthenticator へ通知するための口。実体は AuthRepositoryImpl。
     * リフレッシュ失敗時にセッションを未認証へ倒す。
     */
    @Provides
    @Singleton
    fun provideSessionLostNotifier(impl: AuthRepositoryImpl): SessionLostNotifier = impl

    /** domain を Android 非依存に保つため、Build への参照はここに閉じる。 */
    @Provides
    @Singleton
    fun provideDeviceNameProvider(
        @ApplicationContext context: Context,
    ): DeviceNameProvider = object : DeviceNameProvider {
        override val deviceName: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
    }
}
