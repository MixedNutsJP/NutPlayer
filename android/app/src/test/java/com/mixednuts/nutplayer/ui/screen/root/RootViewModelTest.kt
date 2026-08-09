package com.mixednuts.nutplayer.ui.screen.root

import com.mixednuts.nutplayer.deeplink.HandoffCodeReceiver
import com.mixednuts.nutplayer.domain.auth.Credentials
import com.mixednuts.nutplayer.domain.auth.HandoffCode
import com.mixednuts.nutplayer.domain.auth.Permission
import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.auth.User
import com.mixednuts.nutplayer.domain.auth.UserId
import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.repository.AppSettings
import com.mixednuts.nutplayer.domain.repository.AuthRepository
import com.mixednuts.nutplayer.domain.repository.SettingsRepository
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.domain.usecase.ExchangeHandoffCodeUseCase
import com.mixednuts.nutplayer.domain.usecase.ObserveSessionUseCase
import com.mixednuts.nutplayer.domain.usecase.RestoreSessionUseCase
import com.mixednuts.nutplayer.ui.navigation.Destination
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 起動の振り分けと、招待リンクからの引き継ぎ（docs/adr/0021）。
 *
 * **交換の結果で入口が変わる**ため、[decide] と交換が競合すると
 * 「ログイン済みなのにログイン画面へ落ちる」経路が生まれる。直列化を固定する。
 */
class RootViewModelTest {

    private class FakeSettingsRepository(hasToken: Boolean) : SettingsRepository {
        private val settings = MutableStateFlow(
            AppSettings.Empty.copy(
                serverBaseUrl = "https://example.test",
                hasAuthToken = hasToken,
            ),
        )

        override fun observeSettings(): Flow<AppSettings> = settings.asStateFlow()
        override suspend fun updateServerBaseUrl(url: String) = Unit
        override suspend fun updateAudioCacheLimitBytes(bytes: Long) = Unit
        override suspend fun updateCellularStreamingEnabled(enabled: Boolean) = Unit
        override suspend fun updateStreamQualityOnUnmetered(quality: StreamQuality) = Unit
        override suspend fun updateStreamQualityOnMetered(quality: StreamQuality) = Unit
    }

    private class FakeAuthRepository : AuthRepository {
        private val sessionState = MutableStateFlow<Session>(Session.Unauthenticated)

        var exchangeResult: AppResult<User> = AppResult.Success(USER)
        var exchangeCalls: Int = 0
        var exchangedCodes: MutableList<String> = mutableListOf()

        override fun observeSession(): Flow<Session> = sessionState.asStateFlow()

        override suspend fun restoreSession(): AppResult<Session> =
            AppResult.Success(sessionState.value)

        override suspend fun logIn(
            credentials: Credentials,
            deviceName: String,
        ): AppResult<User> = AppResult.Failure(AppError.Unauthorized)

        override suspend fun exchangeHandoffCode(code: HandoffCode): AppResult<User> {
            exchangeCalls++
            exchangedCodes.add(code.value)
            val result = exchangeResult
            if (result is AppResult.Success) {
                sessionState.value = Session.Authenticated(result.value)
            }
            return result
        }

        override suspend fun logOut(): AppResult<Unit> = AppResult.Success(Unit)
    }

    private val dispatcher = StandardTestDispatcher()
    private val auth = FakeAuthRepository()
    private val receiver = HandoffCodeReceiver()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(hasStoredToken: Boolean = false) = RootViewModel(
        restoreSession = RestoreSessionUseCase(auth),
        settingsRepository = FakeSettingsRepository(hasStoredToken),
        exchangeHandoffCode = ExchangeHandoffCodeUseCase(auth),
        handoffCodeReceiver = receiver,
        observeSession = ObserveSessionUseCase(auth),
    )

    @Test
    fun `コードが無ければ引き継ぎは始まらない`() = runTest {
        val model = viewModel()
        advanceUntilIdle()

        assertEquals(HandoffStatus.Idle, model.handoff.value)
        assertEquals(0, auth.exchangeCalls)
    }

    @Test
    fun `コードを受け取ると交換して成功にする`() = runTest {
        val model = viewModel()
        receiver.offer(HandoffCode("abc123"))
        advanceUntilIdle()

        assertEquals(HandoffStatus.Succeeded, model.handoff.value)
        assertEquals(listOf("abc123"), auth.exchangedCodes)
    }

    /** 起動直後は decide が Login を指しているので、交換側で入口を上書きする。 */
    @Test
    fun `引き継ぎに成功したらライブラリを入口にする`() = runTest {
        val model = viewModel()
        receiver.offer(HandoffCode("abc123"))
        advanceUntilIdle()

        assertEquals(RootUiState.Routed(Destination.Library), model.state.value)
    }

    @Test
    fun `トークンが無い状態で起動したらログイン画面へ振り分ける`() = runTest {
        val model = viewModel()
        advanceUntilIdle()

        assertEquals(RootUiState.Routed(Destination.Login), model.state.value)
    }

    @Test
    fun `交換が失敗したら理由を添えて失敗にする`() = runTest {
        auth.exchangeResult = AppResult.Failure(AppError.Unauthorized)
        val model = viewModel()
        receiver.offer(HandoffCode("expired"))
        advanceUntilIdle()

        assertEquals(HandoffStatus.Failed(AppError.Unauthorized), model.handoff.value)
    }

    /** 失敗しても入口は decide の判断のまま。勝手にライブラリへ入れない。 */
    @Test
    fun `交換が失敗したら入口を書き換えない`() = runTest {
        auth.exchangeResult = AppResult.Failure(AppError.Unauthorized)
        val model = viewModel()
        receiver.offer(HandoffCode("expired"))
        advanceUntilIdle()

        assertEquals(RootUiState.Routed(Destination.Login), model.state.value)
    }

    /** 2回目の交換は必ず 401 になる。再送しないことを固定する（docs/adr/0021 決定1）。 */
    @Test
    fun `同じコードを二度交換しない`() = runTest {
        val model = viewModel()
        receiver.offer(HandoffCode("abc123"))
        advanceUntilIdle()

        assertEquals(1, auth.exchangeCalls)

        // 購読し直しても再送されないこと。
        advanceUntilIdle()

        assertEquals(1, auth.exchangeCalls)
        assertTrue(model.handoff.value is HandoffStatus.Succeeded)
    }

    @Test
    fun `閉じたら待機に戻る`() = runTest {
        auth.exchangeResult = AppResult.Failure(AppError.Unauthorized)
        val model = viewModel()
        receiver.offer(HandoffCode("expired"))
        advanceUntilIdle()

        model.onHandoffHandled()

        assertEquals(HandoffStatus.Idle, model.handoff.value)
    }

    private companion object {
        val USER = User(
            id = UserId(1),
            username = "tukasa",
            displayName = "tukasa",
            permissions = setOf(Permission.MUSIC_READ),
        )
    }
}
