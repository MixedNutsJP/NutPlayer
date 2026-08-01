package com.mixednuts.nutplayer.data.repository

import com.mixednuts.nutplayer.data.preference.SessionStore
import com.mixednuts.nutplayer.data.remote.ErrorMapper
import com.mixednuts.nutplayer.data.remote.api.AuthApi
import com.mixednuts.nutplayer.data.remote.dto.ExchangeRequestDto
import com.mixednuts.nutplayer.data.remote.dto.LoginRequestDto
import com.mixednuts.nutplayer.data.remote.dto.LoginResponseDto
import com.mixednuts.nutplayer.data.remote.dto.RefreshRequestDto
import com.mixednuts.nutplayer.data.remote.dto.RefreshResponseDto
import com.mixednuts.nutplayer.data.remote.dto.UserDto
import com.mixednuts.nutplayer.data.remote.mapper.UserDtoMapper
import com.mixednuts.nutplayer.domain.auth.HandoffCode
import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

/**
 * 起動時のセッション復元。
 *
 * AuthApi は認証なしの OkHttpClient に属するため TokenAuthenticator が効かない。
 * 期限切れの自動更新をここで自前に行わないと、1時間ごとに再ログインを強いることになる。
 * 一度作り込んだ不具合なので回帰テストで固定する。
 */
class AuthRepositoryImplTest {

    private class FakeSessionStore : SessionStore {
        private var access: String? = null
        private var refresh: String? = null
        private var expiresAt: Long = 0L

        override fun readAccessToken(): String? = access
        override fun readRefreshToken(): String? = refresh
        override fun save(accessToken: String, refreshToken: String, expiresAtEpochMs: Long) {
            access = accessToken
            refresh = refreshToken
            expiresAt = expiresAtEpochMs
        }
        override fun isAccessTokenExpired(nowEpochMs: Long): Boolean = expiresAt <= nowEpochMs
        override fun hasSession(): Boolean = refresh != null
        override fun clear() {
            access = null
            refresh = null
            expiresAt = 0L
        }
    }

    /** 呼び出しを記録し、応答を差し替えられる AuthApi。 */
    private class FakeAuthApi : AuthApi {
        var meResponses: MutableList<Result<UserDto>> = mutableListOf()
        var refreshResult: Result<RefreshResponseDto> =
            Result.success(RefreshResponseDto("access-2", "refresh-2", 3600))
        var refreshCalls: Int = 0
        var meCalls: Int = 0

        override suspend fun logIn(request: LoginRequestDto): LoginResponseDto =
            LoginResponseDto("access-1", "refresh-1", 3600, user())

        override suspend fun refresh(request: RefreshRequestDto): RefreshResponseDto {
            refreshCalls++
            return refreshResult.getOrThrow()
        }

        override suspend fun logOut(request: RefreshRequestDto) = Unit

        var exchangeResult: Result<LoginResponseDto> =
            Result.success(LoginResponseDto("access-h", "refresh-h", 3600, user()))
        var exchangeCalls: Int = 0

        override suspend fun exchange(request: ExchangeRequestDto): LoginResponseDto {
            exchangeCalls++
            return exchangeResult.getOrThrow()
        }

        override suspend fun me(authorization: String): UserDto {
            meCalls++
            val next = meResponses.removeFirstOrNull() ?: Result.success(user())
            return next.getOrThrow()
        }

        private fun user() = UserDto(1, "tukasa", "tukasa", listOf("music.read"))
    }

    private val store = FakeSessionStore()
    private val api = FakeAuthApi()
    private val repository = AuthRepositoryImpl(
        authApi = api,
        sessionStore = store,
        userMapper = UserDtoMapper(),
        errorMapper = ErrorMapper(Json { ignoreUnknownKeys = true }),
    )

    private fun unauthorized(): Throwable = HttpException(
        Response.error<UserDto>(401, """{"error":{"code":"unauthorized"}}"""
            .toResponseBody("application/json".toMediaType())),
    )

    @Test
    fun `リフレッシュトークンが無ければ未認証を返す`() = runTest {
        val result = repository.restoreSession()

        assertEquals(AppResult.Success(Session.Unauthenticated), result)
        assertEquals(0, api.meCalls)
    }

    @Test
    fun `アクセストークンが期限切れなら me より先に更新する`() = runTest {
        store.save("access-1", "refresh-1", expiresAtEpochMs = 0L) // 常に期限切れ

        val result = repository.restoreSession()

        assertTrue(result is AppResult.Success)
        assertEquals(1, api.refreshCalls)
        // 更新後のトークンで保存し直されていること。
        assertEquals("access-2", store.readAccessToken())
        assertEquals("refresh-2", store.readRefreshToken())
    }

    @Test
    fun `期限内でも me が 401 なら1回だけ更新して再試行する`() = runTest {
        store.save("access-1", "refresh-1", expiresAtEpochMs = Long.MAX_VALUE)
        api.meResponses.add(Result.failure(unauthorized()))

        val result = repository.restoreSession()

        assertTrue(result is AppResult.Success)
        assertEquals(1, api.refreshCalls)
        assertEquals(2, api.meCalls)
    }

    @Test
    fun `更新にも失敗したらトークンを破棄して未認証にする`() = runTest {
        store.save("access-1", "refresh-1", expiresAtEpochMs = Long.MAX_VALUE)
        api.meResponses.add(Result.failure(unauthorized()))
        api.refreshResult = Result.failure(unauthorized())

        val result = repository.restoreSession()

        assertTrue(result is AppResult.Failure)
        assertNull(store.readRefreshToken())
    }

    @Test
    fun `通信不能ではトークンを破棄しない`() = runTest {
        store.save("access-1", "refresh-1", expiresAtEpochMs = Long.MAX_VALUE)
        api.meResponses.add(Result.failure(IOException("offline")))

        val result = repository.restoreSession()

        assertTrue(result is AppResult.Failure)
        // 圏外で起動しただけで再ログインさせない。
        assertNotNull(store.readRefreshToken())
        assertEquals("refresh-1", store.readRefreshToken())
    }

    @Test
    fun `引き継ぎに成功したらトークンを保存して認証済みにする`() = runTest {
        val result = repository.exchangeHandoffCode(HandoffCode("abc123"))

        assertTrue(result is AppResult.Success)
        assertEquals("access-h", store.readAccessToken())
        assertEquals("refresh-h", store.readRefreshToken())
        assertEquals(
            Session.Authenticated((result as AppResult.Success).value),
            repository.observeSession().first(),
        )
    }

    /** サーバは交換した時点でコードを無効化する。2回目は必ず 401 になる（docs/adr/0021）。 */
    @Test
    fun `引き継ぎは1回しか呼ばない`() = runTest {
        repository.exchangeHandoffCode(HandoffCode("abc123"))

        assertEquals(1, api.exchangeCalls)
    }

    @Test
    fun `引き継ぎが失敗しても呼び直さない`() = runTest {
        api.exchangeResult = Result.failure(unauthorized())

        val result = repository.exchangeHandoffCode(HandoffCode("expired"))

        assertTrue(result is AppResult.Failure)
        assertEquals(AppError.Unauthorized, (result as AppResult.Failure).error)
        assertEquals(1, api.exchangeCalls)
    }

    /**
     * 無効なのは保存済みトークンではなく、いま提示したコードの方。
     * ログイン中の人が古いリンクを踏んだだけでログアウトさせない。
     */
    @Test
    fun `引き継ぎに失敗しても既存のセッションを壊さない`() = runTest {
        store.save("access-1", "refresh-1", expiresAtEpochMs = Long.MAX_VALUE)
        api.exchangeResult = Result.failure(unauthorized())

        repository.exchangeHandoffCode(HandoffCode("expired"))

        assertEquals("access-1", store.readAccessToken())
        assertEquals("refresh-1", store.readRefreshToken())
    }
}
