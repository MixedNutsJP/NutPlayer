package com.mixednuts.nutplayer.data.fake

import com.mixednuts.nutplayer.domain.auth.Credentials
import com.mixednuts.nutplayer.domain.auth.HandoffCode
import com.mixednuts.nutplayer.domain.auth.Permission
import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.auth.User
import com.mixednuts.nutplayer.domain.auth.UserId
import com.mixednuts.nutplayer.domain.repository.AuthRepository
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.domain.result.ForbiddenReason
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * サーバ完成前の先行開発用（docs/adr/0007）。
 *
 * **失敗経路も再現できるようにしてある。** ログイン画面のエラー表示は正常系より
 * 壊れやすく、実 API を待たずに詰めておきたいため。
 *
 * | ユーザ名 | 結果 |
 * |---|---|
 * | `disabled` | 403 アカウント停止 |
 * | `noperm`   | 403 権限なし |
 * | `locked`   | 429 試行回数超過 |
 * | `offline`  | 通信エラー |
 * | その他 + パスワード `password` | 成功 |
 * | その他 | 401 認証失敗 |
 */
@Singleton
class FakeAuthRepository @Inject constructor() : AuthRepository {

    private val sessionState = MutableStateFlow<Session>(Session.Unauthenticated)

    override fun observeSession(): Flow<Session> = sessionState.asStateFlow()

    override suspend fun restoreSession(): AppResult<Session> =
        AppResult.Success(sessionState.value)

    override suspend fun logIn(
        credentials: Credentials,
        deviceName: String,
    ): AppResult<User> = when {
        credentials.username == USER_DISABLED ->
            AppResult.Failure(AppError.Forbidden(ForbiddenReason.ACCOUNT_DISABLED))

        credentials.username == USER_NO_PERMISSION ->
            AppResult.Failure(AppError.Forbidden(ForbiddenReason.NO_PERMISSION))

        credentials.username == USER_LOCKED -> AppResult.Failure(AppError.RateLimited)

        credentials.username == USER_OFFLINE ->
            AppResult.Failure(AppError.Network("fake offline"))

        credentials.password == VALID_PASSWORD -> {
            val user = User(
                id = UserId(1),
                username = credentials.username,
                displayName = credentials.username,
                permissions = setOf(Permission.MUSIC_READ),
            )
            sessionState.value = Session.Authenticated(user)
            AppResult.Success(user)
        }

        else -> AppResult.Failure(AppError.Unauthorized)
    }

    /**
     * 引き継ぎも失敗経路を再現できるようにしておく。
     * [INVALID_CODE] 以外なら成功し、`handoff` というユーザでログインしたことにする。
     */
    override suspend fun exchangeHandoffCode(code: HandoffCode): AppResult<User> =
        if (code.value == INVALID_CODE) {
            AppResult.Failure(AppError.Unauthorized)
        } else {
            val user = User(
                id = UserId(2),
                username = HANDOFF_USER,
                displayName = HANDOFF_USER,
                permissions = setOf(Permission.MUSIC_READ),
            )
            sessionState.value = Session.Authenticated(user)
            AppResult.Success(user)
        }

    override suspend fun logOut(): AppResult<Unit> {
        sessionState.value = Session.Unauthenticated
        return AppResult.Success(Unit)
    }

    private companion object {
        const val VALID_PASSWORD = "password"
        const val INVALID_CODE = "expired"
        const val HANDOFF_USER = "handoff"
        const val USER_DISABLED = "disabled"
        const val USER_NO_PERMISSION = "noperm"
        const val USER_LOCKED = "locked"
        const val USER_OFFLINE = "offline"
    }
}
