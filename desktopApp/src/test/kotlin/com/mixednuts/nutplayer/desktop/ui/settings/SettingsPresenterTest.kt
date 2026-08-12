package com.mixednuts.nutplayer.desktop.ui.settings

import com.mixednuts.nutplayer.desktop.data.AudioCacheSettings
import com.mixednuts.nutplayer.desktop.stream.AudioCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.util.concurrent.atomic.AtomicLong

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

    /** 数え終わる（`isMeasuring` が下りる）まで待って、そのときの状態を返す。 */
    private fun SettingsPresenter.awaitSettled(action: (SettingsPresenter) -> Unit): SettingsUiState {
        action(this)
        return runBlocking {
            withTimeout(SETTLE_TIMEOUT_MS) { uiState.first { !it.isMeasuring } }
        }
    }

    private fun presenterOn(settings: AudioCacheSettings, directory: Path): SettingsPresenter {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scopes.add(scope)
        return SettingsPresenter(
            settings = settings,
            cache = AudioCache(directory) { settings.audioCacheLimitBytes },
            scope = scope,
        )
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
        override val serverBaseUrl: String = "https://nutstream.test",
    ) : AudioCacheSettings {

        private val limit = AtomicLong(limitBytes)
        private val writes = AtomicLong(0)

        override val audioCacheLimitBytes: Long get() = limit.get()

        val writeCount: Int get() = writes.get().toInt()

        override fun setAudioCacheLimitBytes(bytes: Long) {
            limit.set(bytes)
            writes.incrementAndGet()
        }
    }

    private companion object {
        const val SETTLE_TIMEOUT_MS = 5_000L
    }
}
