package com.mixednuts.nutplayer.ui.screen.root

import com.mixednuts.nutplayer.deeplink.HandoffLink
import com.mixednuts.nutplayer.deeplink.HandoffLinkReceiver
import com.mixednuts.nutplayer.deeplink.HandoffServerUrl
import com.mixednuts.nutplayer.domain.library.LibrarySource
import com.mixednuts.nutplayer.domain.library.LibrarySourceGateway
import com.mixednuts.nutplayer.openfile.OpenFilePlayback
import com.mixednuts.nutplayer.openfile.OpenFileReceiver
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

    private class FakeSettingsRepository(
        hasToken: Boolean,
        serverBaseUrl: String = "https://example.test",
    ) : SettingsRepository {
        private val settings = MutableStateFlow(
            AppSettings.Empty.copy(
                serverBaseUrl = serverBaseUrl,
                hasAuthToken = hasToken,
            ),
        )

        /** 保存された接続先。**保存しないことの検証**にも使う。 */
        val savedServerUrls: MutableList<String> = mutableListOf()

        override fun observeSettings(): Flow<AppSettings> = settings.asStateFlow()
        override suspend fun updateServerBaseUrl(url: String) {
            savedServerUrls += url
            settings.value = settings.value.copy(serverBaseUrl = url)
        }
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
    private val receiver = HandoffLinkReceiver()

    /** 外から開かれた音源の受け口（docs/adr/0079 決定6）。**実体で足りる**（Channel だけ）。 */
    private val openFileReceiver = OpenFileReceiver()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        hasStoredToken: Boolean = false,
        settings: FakeSettingsRepository = FakeSettingsRepository(hasStoredToken),
        /**
         * 出所（docs/adr/0076 決定7）。
         *
         * **既定はオンライン。** 既存の試験はどれも引き継ぎログインと
         * セッションの振り分けを見ているので、出所を選び終えた状態から始める。
         */
        sources: FakeLibrarySourceGateway = FakeLibrarySourceGateway(LibrarySource.Online),
        /** 外から開かれた1曲（docs/adr/0079）。**既定では何も開かれていない。** */
        openFiles: FakeOpenFilePlayback = FakeOpenFilePlayback(),
    ) = RootViewModel(
        restoreSession = RestoreSessionUseCase(auth),
        settingsRepository = settings,
        librarySources = sources,
        openFilePlayer = openFiles,
        openFileReceiver = openFileReceiver,
        exchangeHandoffCode = ExchangeHandoffCodeUseCase(auth),
        handoffLinkReceiver = receiver,
        observeSession = ObserveSessionUseCase(auth),
    )

    /**
     * 外から開かれた1曲の偽物。**開かれた URI を覚える。**
     */
    private class FakeOpenFilePlayback : OpenFilePlayback {

        val opened = mutableListOf<String>()

        override suspend fun open(uriString: String) {
            opened.add(uriString)
        }

        override fun hasOpened(): Boolean = opened.isNotEmpty()
    }

    /**
     * 出所の偽物。
     *
     * **反映した回数を覚える。** 起動のたびに反映されることと、
     * 選んだときに保存されることを別々に確かめられるようにする。
     */
    private class FakeLibrarySourceGateway(initial: LibrarySource?) : LibrarySourceGateway {

        private val state = MutableStateFlow(initial)

        val applied = mutableListOf<LibrarySource>()

        override fun observe(): Flow<LibrarySource?> = state

        override suspend fun read(): LibrarySource? = state.value

        override suspend fun choose(source: LibrarySource) {
            state.value = source
            apply(source)
        }

        override suspend fun apply(source: LibrarySource) {
            applied.add(source)
        }
    }

    /** 接続先未設定の端末（新規インストール相当）。 */
    private fun unconfigured() = FakeSettingsRepository(hasToken = false, serverBaseUrl = "")

    private fun link(code: String, server: String? = null) = HandoffLink(
        code = HandoffCode(code),
        server = HandoffServerUrl.of(server),
    )

    // ---- 外から開かれた1曲（docs/adr/0079 決定2・11） ----

    /**
     * **出所を選んでいなくても鳴らす**（決定11）。
     *
     * 「音楽を開いたのに設定を聞かれる」を起こさない。
     */
    @Test
    fun `出所が未選択でも外から開かれた曲を鳴らす`() = runTest {
        val openFiles = FakeOpenFilePlayback()
        val model = viewModel(
            sources = FakeLibrarySourceGateway(null),
            openFiles = openFiles,
        )
        advanceUntilIdle()

        // 選択画面へ送られている（まだ何も開かれていない）。
        assertEquals(RootUiState.Routed(Destination.SourceChooser), model.state.value)

        openFileReceiver.offer("content://example/x.flac")
        advanceUntilIdle()

        assertEquals(listOf("content://example/x.flac"), openFiles.opened)
        assertTrue(
            "再生画面へ送られていない: ${model.state.value}",
            (model.state.value as? RootUiState.Routed)?.start is Destination.Player,
        )
    }

    /** 抱えているなら、**振り分けが選択画面へ戻さない**（決定11）。 */
    @Test
    fun `抱えているときは選択画面へ戻さない`() = runTest {
        val openFiles = FakeOpenFilePlayback()
        openFiles.opened.add("content://example/x.flac")

        val model = viewModel(
            sources = FakeLibrarySourceGateway(null),
            openFiles = openFiles,
        )
        advanceUntilIdle()

        assertTrue(
            "選択画面へ戻された: ${model.state.value}",
            (model.state.value as? RootUiState.Routed)?.start is Destination.Player,
        )
    }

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
        receiver.offer(link("abc123"))
        advanceUntilIdle()

        assertEquals(HandoffStatus.Succeeded, model.handoff.value)
        assertEquals(listOf("abc123"), auth.exchangedCodes)
    }

    /** 起動直後は decide が Login を指しているので、交換側で入口を上書きする。 */
    @Test
    fun `引き継ぎに成功したらライブラリを入口にする`() = runTest {
        val model = viewModel()
        receiver.offer(link("abc123"))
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
        receiver.offer(link("expired"))
        advanceUntilIdle()

        assertEquals(HandoffStatus.Failed(AppError.Unauthorized), model.handoff.value)
    }

    /** 失敗しても入口は decide の判断のまま。勝手にライブラリへ入れない。 */
    @Test
    fun `交換が失敗したら入口を書き換えない`() = runTest {
        auth.exchangeResult = AppResult.Failure(AppError.Unauthorized)
        val model = viewModel()
        receiver.offer(link("expired"))
        advanceUntilIdle()

        assertEquals(RootUiState.Routed(Destination.Login), model.state.value)
    }

    /** 2回目の交換は必ず 401 になる。再送しないことを固定する（docs/adr/0021 決定1）。 */
    @Test
    fun `同じコードを二度交換しない`() = runTest {
        val model = viewModel()
        receiver.offer(link("abc123"))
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
        receiver.offer(link("expired"))
        advanceUntilIdle()

        model.onHandoffHandled()

        assertEquals(HandoffStatus.Idle, model.handoff.value)
    }

    // -------------------------------------- 接続先の受け入れ（docs/adr/0028）

    @Test
    fun `未設定の端末に server つきが届いたら確認を出す`() = runTest {
        val settings = unconfigured()
        val model = viewModel(settings = settings)
        receiver.offer(link("abc123", "https://music.example.invalid"))
        advanceUntilIdle()

        assertEquals(
            HandoffStatus.ConfirmingServer("music.example.invalid"),
            model.handoff.value,
        )
        // **確認前に交換も保存もしない。**
        assertEquals(0, auth.exchangeCalls)
        assertEquals(emptyList<String>(), settings.savedServerUrls)
    }

    @Test
    fun `接続を承諾したら保存してから交換する`() = runTest {
        val settings = unconfigured()
        val model = viewModel(settings = settings)
        receiver.offer(link("abc123", "https://music.example.invalid"))
        advanceUntilIdle()

        model.onServerConfirmed()
        advanceUntilIdle()

        assertEquals(listOf("https://music.example.invalid"), settings.savedServerUrls)
        assertEquals(listOf("abc123"), auth.exchangedCodes)
        assertEquals(HandoffStatus.Succeeded, model.handoff.value)
    }

    @Test
    fun `やめたら保存も交換もしない`() = runTest {
        val settings = unconfigured()
        val model = viewModel(settings = settings)
        receiver.offer(link("abc123", "https://music.example.invalid"))
        advanceUntilIdle()

        model.onServerRejected()
        advanceUntilIdle()

        assertEquals(emptyList<String>(), settings.savedServerUrls)
        assertEquals(0, auth.exchangeCalls)
        assertEquals(HandoffStatus.Idle, model.handoff.value)
    }

    /** 断った後に承諾を呼んでも復活しない。ダイアログの二度押し対策。 */
    @Test
    fun `やめた後に承諾しても何も起きない`() = runTest {
        val settings = unconfigured()
        val model = viewModel(settings = settings)
        receiver.offer(link("abc123", "https://music.example.invalid"))
        advanceUntilIdle()

        model.onServerRejected()
        model.onServerConfirmed()
        advanceUntilIdle()

        assertEquals(emptyList<String>(), settings.savedServerUrls)
        assertEquals(0, auth.exchangeCalls)
    }

    /**
     * **設定済みの端末はリンク1つで向け替えられない。**
     * 確認も出さず、既存の接続先のまま交換だけを行う。
     */
    @Test
    fun `設定済みなら server を無視して交換する`() = runTest {
        val settings = FakeSettingsRepository(hasToken = false)
        val model = viewModel(settings = settings)
        receiver.offer(link("abc123", "https://evil.example"))
        advanceUntilIdle()

        assertEquals(emptyList<String>(), settings.savedServerUrls)
        assertEquals(listOf("abc123"), auth.exchangedCodes)
        assertEquals(HandoffStatus.Succeeded, model.handoff.value)
    }

    /** 古いリンク。未設定のままなので交換は失敗するが、確認は出さない。 */
    @Test
    fun `server が無ければ確認を出さずに交換へ進む`() = runTest {
        auth.exchangeResult = AppResult.Failure(AppError.Network("unreachable"))
        val settings = unconfigured()
        val model = viewModel(settings = settings)
        receiver.offer(link("abc123"))
        advanceUntilIdle()

        assertEquals(emptyList<String>(), settings.savedServerUrls)
        assertEquals(1, auth.exchangeCalls)
        assertTrue(model.handoff.value is HandoffStatus.Failed)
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
