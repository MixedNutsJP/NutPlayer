package com.mixednuts.nutplayer.data.repository

import com.mixednuts.nutplayer.data.preference.SessionStore
import com.mixednuts.nutplayer.data.remote.ErrorMapper
import com.mixednuts.nutplayer.data.remote.api.AuthApi
import com.mixednuts.nutplayer.data.remote.authenticator.SessionLostNotifier
import com.mixednuts.nutplayer.data.remote.dto.ExchangeRequestDto
import com.mixednuts.nutplayer.data.remote.dto.LoginRequestDto
import com.mixednuts.nutplayer.data.remote.dto.LoginResponseDto
import com.mixednuts.nutplayer.data.remote.dto.RefreshRequestDto
import com.mixednuts.nutplayer.data.remote.mapper.UserDtoMapper
import com.mixednuts.nutplayer.data.remote.runCatchingApi
import com.mixednuts.nutplayer.domain.auth.Credentials
import com.mixednuts.nutplayer.domain.auth.HandoffCode
import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.auth.User
import com.mixednuts.nutplayer.domain.repository.AuthRepository
import com.mixednuts.nutplayer.domain.result.AppError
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

    /**
     * 起動時のセッション復元。
     *
     * AuthApi は認証なしの OkHttpClient に属するため TokenAuthenticator が効かない。
     * アクセストークンの期限切れをここで自前に処理しないと、1時間ごとに再ログインを
     * 強いることになる（リフレッシュトークンは90日有効なのに）。
     */
    override suspend fun restoreSession(): AppResult<Session> {
        val refreshToken = sessionStore.readRefreshToken()
        if (refreshToken.isNullOrBlank()) {
            sessionState.value = Session.Unauthenticated
            return AppResult.Success(Session.Unauthenticated)
        }

        // 期限切れが分かっているなら /me を試すまでもなく先に更新する。
        val accessToken = sessionStore.readAccessToken()
        if (accessToken.isNullOrBlank() ||
            sessionStore.isAccessTokenExpired(System.currentTimeMillis())
        ) {
            val refreshed = refreshTokens(refreshToken)
            if (refreshed is AppResult.Failure) {
                return finishRestore(refreshed.error)
            }
        }

        val first = fetchCurrentUser()
        if (first is AppResult.Success) {
            return AppResult.Success(authenticate(first.value))
        }

        val error = (first as AppResult.Failure).error
        if (error !is AppError.Unauthorized) {
            return finishRestore(error)
        }

        // 期限内のはずでも失効していることがある。1回だけ更新して再試行する。
        val refreshed = refreshTokens(refreshToken)
        if (refreshed is AppResult.Failure) {
            return finishRestore(refreshed.error)
        }
        return when (val retry = fetchCurrentUser()) {
            is AppResult.Success -> AppResult.Success(authenticate(retry.value))
            is AppResult.Failure -> finishRestore(retry.error)
        }
    }

    private suspend fun fetchCurrentUser(): AppResult<User> {
        val token = sessionStore.readAccessToken()
        if (token.isNullOrBlank()) {
            return AppResult.Failure(AppError.Unauthorized)
        }
        return errorMapper.runCatchingApi { userMapper.toDomain(authApi.me("Bearer $token")) }
    }

    private suspend fun refreshTokens(refreshToken: String): AppResult<Unit> =
        errorMapper.runCatchingApi {
            val response = authApi.refresh(RefreshRequestDto(refreshToken))
            sessionStore.save(
                accessToken = response.accessToken,
                refreshToken = response.refreshToken,
                expiresAtEpochMs = System.currentTimeMillis() +
                    response.expiresInSeconds * MILLIS,
            )
        }

    private fun authenticate(user: User): Session {
        val session = Session.Authenticated(user)
        sessionState.value = session
        return session
    }

    /**
     * 復元に失敗したときの後始末。
     *
     * 認証が否定された場合のみトークンを破棄する。通信不能で消してしまうと、
     * 圏外で起動しただけで再ログインが必要になる。
     */
    private fun finishRestore(error: AppError): AppResult<Session> {
        if (error is AppError.Unauthorized || error is AppError.Forbidden) {
            clearLocalSession()
        } else {
            sessionState.value = Session.Unauthenticated
        }
        return AppResult.Failure(error)
    }

    override suspend fun logIn(
        credentials: Credentials,
        deviceName: String,
    ): AppResult<User> = errorMapper.runCatchingApi {
        persistSession(
            authApi.logIn(
                LoginRequestDto(
                    username = credentials.username,
                    password = credentials.password,
                    deviceName = deviceName,
                ),
            ),
        )
    }

    /**
     * 招待リンクからの引き継ぎ（docs/adr/0021）。
     *
     * **再試行しない。** サーバは交換した時点でコードを無効化するため、
     * 2回目は必ず 401 になる。失敗したら招待ページを開き直してもらうしかない。
     *
     * **失敗しても [sessionStore] を触らない。** すでにログイン中の人が古いリンクを
     * 踏んだだけでログアウトさせないため。無効なのは保存済みトークンではなく、
     * いま提示したコードの方である（[finishRestore] とは事情が違う）。
     */
    override suspend fun exchangeHandoffCode(code: HandoffCode): AppResult<User> =
        errorMapper.runCatchingApi {
            persistSession(authApi.exchange(ExchangeRequestDto(code.value)))
        }

    /**
     * ログインと引き継ぎで共通の後処理。
     *
     * 契約上どちらの応答も同一形状なので（docs/04-api-design.md §2.6）、処理も1本にする。
     * **「引き継ぎで作ったセッション」という特別な状態を作らない**ことで、
     * リフレッシュもログアウトも既存経路がそのまま効く。
     */
    private fun persistSession(response: LoginResponseDto): User {
        sessionStore.save(
            accessToken = response.accessToken,
            refreshToken = response.refreshToken,
            expiresAtEpochMs = System.currentTimeMillis() + response.expiresInSeconds * MILLIS,
        )
        val user = userMapper.toDomain(response.user)
        sessionState.value = Session.Authenticated(user)
        return user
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
