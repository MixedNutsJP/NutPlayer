package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.data.fake.FakeAuthRepository
import com.mixednuts.nutplayer.data.fake.FakeLibraryRepository
import com.mixednuts.nutplayer.domain.auth.Credentials
import com.mixednuts.nutplayer.domain.playback.RecordingPlaybackController
import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.domain.result.ForbiddenReason
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogOutUseCaseTest {

    private val authRepository = FakeAuthRepository()
    private val libraryRepository = FakeLibraryRepository()
    private val logIn = LogInUseCase(authRepository, object : DeviceNameProvider {
        override val deviceName: String = "Test Device"
    })
    private val playbackController = RecordingPlaybackController()
    private val logOut = LogOutUseCase(authRepository, libraryRepository, playbackController)

    @Test
    fun `ログアウトするとセッションが未認証になりライブラリキャッシュも消える`() = runTest {
        val loggedIn = logIn(Credentials("tukasa", "password"))
        assertTrue(loggedIn is AppResult.Success)
        assertTrue(authRepository.observeSession().first() is Session.Authenticated)
        assertTrue(libraryRepository.observeArtists().first().isNotEmpty())

        logOut()

        assertEquals(Session.Unauthenticated, authRepository.observeSession().first())
        // 会員でなくなった端末に曲目情報を残さない（docs/adr/0008）。
        assertTrue(libraryRepository.observeArtists().first().isEmpty())
    }

    @Test
    fun `停止中アカウントは Forbidden になる`() = runTest {
        val result = logIn(Credentials("disabled", "password"))
        assertEquals(
            AppResult.Failure(AppError.Forbidden(ForbiddenReason.ACCOUNT_DISABLED)),
            result,
        )
    }

    @Test
    fun `パスワード誤りは Unauthorized になる`() = runTest {
        val result = logIn(Credentials("tukasa", "wrong"))
        assertEquals(AppResult.Failure(AppError.Unauthorized), result)
    }
}
