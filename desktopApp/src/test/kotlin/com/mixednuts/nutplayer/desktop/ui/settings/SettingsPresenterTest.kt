package com.mixednuts.nutplayer.desktop.ui.settings

import com.mixednuts.nutplayer.desktop.data.EditableSettings
import com.mixednuts.nutplayer.desktop.log.LogDetail
import com.mixednuts.nutplayer.domain.library.LibrarySource
import com.mixednuts.nutplayer.desktop.stream.AudioCache
import com.mixednuts.nutplayer.desktop.ui.root.SessionEnder
import com.mixednuts.nutplayer.desktop.ui.root.SourceSwitcher
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.usecase.SyncLibraryUseCase
import com.mixednuts.nutplayer.domain.repository.SyncSummary
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.fake.FakeLibraryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * [SettingsPresenter] の検証（docs/adr/0046）。
 *
 * 見たいのは**上限を下げたその場で減ること**。
 * 「次の再生から効く」形に戻ると、画面を見ても効いたか分からなくなる。
 */
class SettingsPresenterTest {

    @Test
    fun `上限を下げるとその場で整理される`() {
        val directory = temporaryDirectory()
        write(directory, "old", size = 100, modifiedMillis = 1_000)
        write(directory, "new", size = 100, modifiedMillis = 3_000)

        val settings = FakeSettings(limitBytes = 1_000)
        val presenter = presenterOn(settings, directory)

        val state = presenter.awaitSettled { it.selectCacheLimit(150) }

        assertEquals(150L, state.cacheLimitBytes)
        assertEquals(150L, settings.audioCacheLimitBytes)
        // 150 を下回るまで古い方から消える。
        assertEquals(100L, state.cacheUsedBytes)
    }

    @Test
    fun `開いたときは数え直すだけで何も消さない`() {
        val directory = temporaryDirectory()
        write(directory, "a", size = 100)
        write(directory, "b", size = 100)

        // 上限を割っているが、refresh は整理しない。
        val settings = FakeSettings(limitBytes = 150)
        val presenter = presenterOn(settings, directory)

        val state = presenter.awaitSettled { it.refresh() }

        assertEquals(200L, state.cacheUsedBytes)
    }

    @Test
    fun `同じ値を選んでも書き込まない`() {
        val directory = temporaryDirectory()
        val settings = FakeSettings(limitBytes = 1_000)
        val presenter = presenterOn(settings, directory)

        presenter.selectCacheLimit(1_000)

        assertEquals(0, settings.writeCount)
    }

    @Test
    fun `接続先はそのまま出す`() {
        val directory = temporaryDirectory()
        val settings = FakeSettings(limitBytes = 1_000, serverBaseUrl = "https://example.test")

        assertEquals("https://example.test", presenterOn(settings, directory).uiState.value.serverBaseUrl)
    }

    @Test
    fun `打ち込んだだけでは接続先は変わらない`() {
        val directory = temporaryDirectory()
        val settings = FakeSettings(limitBytes = 1_000, serverBaseUrl = "https://old.test")
        val ender = FakeSessionEnder()
        val presenter = presenterOn(settings, directory, ender)

        presenter.editServerUrl("https://new.test")

        assertEquals("https://old.test", settings.serverBaseUrl)
        assertEquals(0, ender.count)
    }

    @Test
    fun `保存すると先にログアウトしてから書き込む`() {
        val directory = temporaryDirectory()
        write(directory, "leftover", size = 100)

        // 何がどの順で起きたかを1本の記録に集める。
        val order = ConcurrentLinkedQueue<String>()
        val settings = FakeSettings(limitBytes = 1_000, serverBaseUrl = "https://old.test", order = order)
        val ender = FakeSessionEnder(order)
        val presenter = presenterOn(settings, directory, ender)

        presenter.editServerUrl("https://new.test/")
        val state = presenter.awaitServerUrl(expected = "https://new.test") { it.saveServerUrl() }

        assertEquals("https://new.test", settings.serverBaseUrl)
        // **ログアウト → 差し替え → ログイン画面**の順でなければならない。
        // 前へ出すと退会の要求が新しい接続先へ飛び、後ろへ出すと
        // ログイン画面に古い接続先が出る（docs/adr/0056 決定2）。
        assertEquals(listOf("logOut", "setServerBaseUrl", "returnToLogin"), order.toList())
        assertEquals(1, ender.count)
        // 別サーバの音源が同じ曲 id で残らないようにする（docs/adr/0056 決定3）。
        assertEquals(0L, state.cacheUsedBytes)
        assertEquals(0, directory.toFile().list()?.size)
    }

    @Test
    fun `同じ接続先を打ち直してもログアウトしない`() {
        val directory = temporaryDirectory()
        val settings = FakeSettings(limitBytes = 1_000, serverBaseUrl = "https://same.test")
        val ender = FakeSessionEnder()
        val presenter = presenterOn(settings, directory, ender)

        // 末尾のスラッシュだけ違う形でも「同じ」と見る。
        presenter.editServerUrl("https://same.test/")
        presenter.saveServerUrl()

        assertEquals(0, ender.count)
        assertEquals(ServerUrlStatus.Unchanged, presenter.uiState.value.serverUrlStatus)
    }

    @Test
    fun `URL になっていなければ断ってログアウトしない`() {
        val directory = temporaryDirectory()
        val settings = FakeSettings(limitBytes = 1_000, serverBaseUrl = "https://old.test")
        val ender = FakeSessionEnder()
        val presenter = presenterOn(settings, directory, ender)

        presenter.editServerUrl("example.test")
        presenter.saveServerUrl()

        assertEquals(0, ender.count)
        assertEquals("https://old.test", settings.serverBaseUrl)
        assertTrue(presenter.uiState.value.serverUrlStatus is ServerUrlStatus.Rejected)
    }

    @Test
    fun `ログアウトでは落とした音源を消さない`() {
        val directory = temporaryDirectory()
        write(directory, "keep", size = 100)

        val settings = FakeSettings(limitBytes = 1_000)
        val ender = FakeSessionEnder()
        val presenter = presenterOn(settings, directory, ender)

        presenter.signOut()
        runBlocking { withTimeout(SETTLE_TIMEOUT_MS) { ender.awaitCalled() } }

        // 同じ接続先へ入り直すなら、そのまま使える。
        assertEquals(1, directory.toFile().list()?.size)
    }

    /** 入力欄が [expected] に落ち着くまで待って、そのときの状態を返す。 */
    private fun SettingsPresenter.awaitServerUrl(
        expected: String,
        action: (SettingsPresenter) -> Unit,
    ): SettingsUiState {
        action(this)
        return runBlocking {
            withTimeout(SETTLE_TIMEOUT_MS) { uiState.first { it.serverBaseUrl == expected } }
        }
    }

    @Test
    fun `同期すると曲数を出す`() {
        val directory = temporaryDirectory()
        val presenter = presenterOn(FakeSettings(limitBytes = 1_000), directory)

        presenter.syncLibrary()
        val status = runBlocking {
            withTimeout(SETTLE_TIMEOUT_MS) {
                presenter.uiState.first { it.syncStatus is LibrarySyncStatus.Done }.syncStatus
            }
        }

        // **押したあと黙らない**（docs/adr/0061 決定2）。フェイクは 11 曲。
        assertEquals(11, (status as LibrarySyncStatus.Done).trackCount)
    }

    @Test
    fun `同期の最中はもう一度走らせない`() {
        val directory = temporaryDirectory()
        val library = CountingLibrary()
        val presenter = presenterOn(FakeSettings(limitBytes = 1_000), directory, library = library)

        presenter.syncLibrary()
        presenter.syncLibrary()
        runBlocking {
            withTimeout(SETTLE_TIMEOUT_MS) {
                presenter.uiState.first { it.syncStatus is LibrarySyncStatus.Done }
            }
        }

        assertEquals(1, library.syncCount)
    }

    /** 同期の回数だけ数えるライブラリ。 */
    private class CountingLibrary : LibraryRepository by FakeLibraryRepository() {

        private val calls = AtomicLong(0)

        val syncCount: Int get() = calls.get().toInt()

        override suspend fun sync(): AppResult<SyncSummary> {
            calls.incrementAndGet()
            return AppResult.Success(SyncSummary(updatedCount = 0, deletedCount = 0))
        }
    }

    /** 数え終わる（`isMeasuring` が下りる）まで待って、そのときの状態を返す。 */
    private fun SettingsPresenter.awaitSettled(action: (SettingsPresenter) -> Unit): SettingsUiState {
        action(this)
        return runBlocking {
            withTimeout(SETTLE_TIMEOUT_MS) { uiState.first { !it.isMeasuring } }
        }
    }

    private fun presenterOn(
        settings: EditableSettings,
        directory: Path,
        sessionEnder: SessionEnder = FakeSessionEnder(),
        library: LibraryRepository = FakeLibraryRepository(),
    ): SettingsPresenter {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scopes.add(scope)
        return SettingsPresenter(
            settings = settings,
            cache = AudioCache(directory) { settings.audioCacheLimitBytes },
            sessionEnder = sessionEnder,
            // この試験は出所を切り替えない。**呼ばれたら記録だけする。**
            sourceSwitcher = RecordingSourceSwitcher,
            syncLibrary = SyncLibraryUseCase(library),
            library = library,
            // **`%LOCALAPPDATA%` を触らない。** 一時フォルダの下へ逃がす。
            logDirectory = directory.resolve("logs"),
            scope = scope,
        )
    }

    /** 出所の切り替えは別の試験で見る。ここでは呼ばれないことが前提。 */
    private object RecordingSourceSwitcher : SourceSwitcher {
        override fun switchSource(source: LibrarySource) = Unit
    }

    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
    }

    private fun temporaryDirectory(): Path =
        Files.createTempDirectory("nutplayer-settings").also { it.toFile().deleteOnExit() }

    private fun write(directory: Path, name: String, size: Int, modifiedMillis: Long? = null) {
        val path = directory.resolve(name)
        Files.write(path, ByteArray(size))
        modifiedMillis?.let { Files.setLastModifiedTime(path, FileTime.fromMillis(it)) }
        path.toFile().deleteOnExit()
    }

    /** 実ファイルへ書かない設定。`%LOCALAPPDATA%` を汚さないため。 */
    private class FakeSettings(
        limitBytes: Long,
        serverBaseUrl: String = "https://nutstream.test",
        /** 何がどの順で起きたかの記録。ログアウトとの前後を見るために共有する。 */
        private val order: ConcurrentLinkedQueue<String> = ConcurrentLinkedQueue(),
    ) : EditableSettings {

        private val limit = AtomicLong(limitBytes)
        private val writes = AtomicLong(0)
        private val url = AtomicReference(serverBaseUrl)

        override val serverBaseUrl: String get() = url.get()

        override val audioCacheLimitBytes: Long get() = limit.get()

        val writeCount: Int get() = writes.get().toInt()

        override fun setServerBaseUrl(url: String) {
            order.add("setServerBaseUrl")
            this.url.set(url)
        }

        override fun setAudioCacheLimitBytes(bytes: Long) {
            limit.set(bytes)
            writes.incrementAndGet()
        }

        /** 出所（docs/adr/0070 決定1）。**この試験では切り替えない。** */
        private val source = AtomicReference<LibrarySource?>(LibrarySource.Online)

        override val librarySource: LibrarySource? get() = source.get()

        override fun setLibrarySource(source: LibrarySource) {
            order.add("setLibrarySource")
            this.source.set(source)
        }

        override val offlineRoot: String
            get() = (source.get() as? LibrarySource.Offline)?.root.orEmpty()

        /** 記録の組（docs/adr/0082 決定5）。**既定は標準。** */
        private val detail = AtomicReference(LogDetail.Standard)

        override val logDetail: LogDetail get() = detail.get()

        override fun setLogDetail(detail: LogDetail) {
            order.add("setLogDetail")
            this.detail.set(detail)
        }
    }

    /**
     * ログアウトの口。**差し替えがどこで走ったかを記録する。**
     *
     * 本物と同じく、ログアウト → 渡された仕事 → ログイン画面 の順で進める。
     */
    private class FakeSessionEnder(
        private val order: ConcurrentLinkedQueue<String> = ConcurrentLinkedQueue(),
    ) : SessionEnder {

        private val done = CountDownLatch(1)

        /** `endSession` が呼ばれた回数。 */
        val count: Int get() = order.count { it == "logOut" }

        override suspend fun endSession(betweenLogOutAndLogin: suspend () -> Unit) {
            order.add("logOut")
            betweenLogOutAndLogin()
            order.add("returnToLogin")
            done.countDown()
        }

        suspend fun awaitCalled() {
            withContext(Dispatchers.IO) { done.await() }
        }
    }

    private companion object {
        const val SETTLE_TIMEOUT_MS = 5_000L
    }
}
