package com.mixednuts.nutplayer.data.repository

import com.mixednuts.nutplayer.data.preference.SessionStore
import com.mixednuts.nutplayer.data.remote.ErrorMapper
import com.mixednuts.nutplayer.data.remote.api.AuthApi
import com.mixednuts.nutplayer.data.remote.authenticator.SessionLostNotifier
import com.mixednuts.nutplayer.data.remote.dto.LoginRequestDto
import com.mixednuts.nutplayer.data.remote.dto.RefreshRequestDto
import com.mixednuts.nutplayer.data.remote.mapper.UserDtoMapper
import com.mixednuts.nutplayer.data.remote.runCatchingApi
import com.mixednuts.nutplayer.domain.auth.Credentials
import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.auth.User
import com.mixednuts.nutplayer.domain.repository.AuthRepository
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val authApi: AuthApi,
    private val sessionStore: SessionStore,
    private val userMapper: UserDtoMapper,
    private val errorMapper: ErrorMapper,
) : AuthRepository, SessionLostNotifier {

    private val sessionState = MutableStateFlow<Session>(Session.Unauthenticated)

    override fun observeSession(): Flow<Session> = sessionState.asStateFlow()

    override suspend fun restoreSession(): AppResult<Session> {
        if (!sessionStore.hasSession()) {
            sessionState.value = Session.Unauthenticated
            return AppResult.Success(Session.Unauthenticated)
        }
        val token = sessionStore.readAccessToken()
        if (token.isNullOrBlank()) {
            return AppResult.Success(Session.Unauthenticated)
        }
        val result = errorMapper.runCatchingApi {
            userMapper.toDomain(authApi.me("Bearer $token"))
        }
        return when (result) {
            is AppResult.Success -> {
                val session = Session.Authenticated(result.value)
                sessionState.value = session
                AppResult.Success(session)
            }
            is AppResult.Failure -> {
                // トークンが無効なら破棄して未認証に倒す。エラーは呼び出し側へも返す。
                clearLocalSession()
                AppResult.Failure(result.error)
            }
        }
    }

    override suspend fun logIn(
        credentials: Credentials,
        deviceName: String,
    ): AppResult<User> = errorMapper.runCatchingApi {
        val response = authApi.logIn(
            LoginRequestDto(
                username = credentials.username,
                password = credentials.password,
                deviceName = deviceName,
            ),
        )
        sessionStore.save(
            accessToken = response.accessToken,
            refreshToken = response.refreshToken,
            expiresAtEpochMs = System.currentTimeMillis() + response.expiresInSeconds * MILLIS,
        )
        val user = userMapper.toDomain(response.user)
        sessionState.value = Session.Authenticated(user)
        user
    }

    override suspend fun logOut(): AppResult<Unit> {
        val refreshToken = sessionStore.readRefreshToken()
        val result = if (refreshToken.isNullOrBlank()) {
            AppResult.Success(Unit)
        } else {
            errorMapper.runCatchingApi { authApi.logOut(RefreshRequestDto(refreshToken)) }
        }
        // 通信の成否に関わらず端末側は必ず消す。
        clearLocalSession()
        return result
    }

    /** TokenAuthenticator がリフレッシュに失敗したときに呼ばれる。 */
    override fun notifySessionLost() {
        sessionState.value = Session.Unauthenticated
    }

    private fun clearLocalSession() {
        sessionStore.clear()
        sessionState.value = Session.Unauthenticated
    }

    private companion object {
        const val MILLIS = 1_000L
    }
}
