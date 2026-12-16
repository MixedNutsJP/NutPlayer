package com.mixednuts.nutplayer.desktop.ui.settings

import com.mixednuts.nutplayer.desktop.data.EditableSettings
import com.mixednuts.nutplayer.desktop.log.Log
import com.mixednuts.nutplayer.desktop.log.LogDetail
import com.mixednuts.nutplayer.desktop.stream.AudioCache
import com.mixednuts.nutplayer.desktop.ui.root.SessionEnder
import com.mixednuts.nutplayer.desktop.ui.root.SourceSwitcher
import com.mixednuts.nutplayer.domain.library.LibrarySource
import com.mixednuts.nutplayer.domain.network.ServerUrlCheck
import com.mixednuts.nutplayer.domain.network.ServerUrlInput
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.domain.usecase.SyncLibraryUseCase
import com.mixednuts.nutplayer.desktop.ui.AppErrorText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.nio.file.Path
import kotlin.io.path.createDirectories

/**
 * 設定の面の状態を持つ（docs/adr/0046・0056）。
 *
 * **`ViewModel` と名乗らない**（[LibraryPresenter][com.mixednuts.nutplayer.desktop.ui.library.LibraryPresenter]
 * と同じ理由）。
 *
 * 置き場の大きさを数えるのはディスクを舐める仕事なので、**画面のスレッドで回さない。**
 */
class SettingsPresenter(
    private val settings: EditableSettings,
    private val cache: AudioCache,
    private val sessionEnder: SessionEnder,
    /** 出所を切り替える（docs/adr/0070 決定5）。**ログアウトとは別の口。** */
    private val sourceSwitcher: SourceSwitcher,
    /** ライブラリを取り込み直す（docs/adr/0061）。Android 版と同じユースケース。 */
    private val syncLibrary: SyncLibraryUseCase,
    /** 取り込んだ後の総数を出すために読む。**同期そのものには関わらない。** */
    private val library: LibraryRepository,
    /**
     * 記録の置き場（docs/adr/0082 決定7）。
     *
     * **外から渡す。** `DesktopStorage` を直に掴むと、試験から触ったときに
     * 利用者の `%LOCALAPPDATA%` を作りに行く（`settings` を外に出してあるのと同じ理由）。
     */
    private val logDirectory: Path,
    private val scope: CoroutineScope,
) {
    private val _uiState = MutableStateFlow(
        SettingsUiState.initial(
            serverBaseUrl = settings.serverBaseUrl,
            cacheLimitBytes = settings.audioCacheLimitBytes,
            librarySource = settings.librarySource,
            offlineRoot = settings.offlineRoot,
            logDetail = settings.logDetail,
        ),
    )

    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    /**
     * 画面を開いたときに呼ぶ。数え直すだけで、何も変えない。
     *
     * 入力欄は**保存済みの値に戻す。** 面を閉じて開き直したときに、
     * 打ちかけの文字列が残っていると「これが接続先だ」と読めてしまう。
     */
    fun refresh() {
        _uiState.update {
            it.copy(
                serverBaseUrl = settings.serverBaseUrl,
                serverUrlDraft = settings.serverBaseUrl,
                serverUrlStatus = ServerUrlStatus.Editing,
                isMeasuring = true,
                // 出所は面を開くたびに読み直す。別経路で変わっていることがある。
                librarySource = settings.librarySource,
                offlineRoot = settings.offlineRoot,
                logDetail = settings.logDetail,
            )
        }
        scope.launch {
            val used = withContext(Dispatchers.IO) { cache.sizeBytes() }
            _uiState.update {
                it.copy(
                    cacheLimitBytes = settings.audioCacheLimitBytes,
                    cacheUsedBytes = used,
                    isMeasuring = false,
                )
            }
        }
    }

    /** 入力欄をなぞる。**ここでは保存しない**（docs/adr/0056 決定1）。 */
    fun editServerUrl(value: String) {
        _uiState.update { it.copy(serverUrlDraft = value, serverUrlStatus = ServerUrlStatus.Editing) }
    }

    /**
     * 接続先を切り替える。**「保存」を押したときだけ呼ぶ。**
     *
     * 変わるなら**先にログアウトする**（docs/adr/0056 決定2）。
     * 順序を逆にすると、ログアウトの要求が新しい接続先へ飛ぶ。
     */
    fun saveServerUrl() {
        if (_uiState.value.serverUrlStatus == ServerUrlStatus.Switching) return

        val accepted = when (val check = ServerUrlInput(_uiState.value.serverUrlDraft).check()) {
            is ServerUrlCheck.Rejected -> {
                _uiState.update { it.copy(serverUrlStatus = ServerUrlStatus.Rejected(check.reason)) }
                return
            }

            is ServerUrlCheck.Accepted -> check.url
        }

        // 同じ値を打ち直しただけでログアウトさせない（docs/adr/0030 決定2 と同じ扱い）。
        if (accepted == settings.serverBaseUrl) {
            _uiState.update {
                it.copy(serverUrlDraft = accepted, serverUrlStatus = ServerUrlStatus.Unchanged)
            }
            return
        }

        _uiState.update { it.copy(serverUrlStatus = ServerUrlStatus.Switching) }
        scope.launch {
            // 差し替えは**ログアウトの後・ログイン画面の前**でなければならない。
            // 理由は [SessionEnder.endSession] に書いてある。
            sessionEnder.endSession {
                settings.setServerBaseUrl(accepted)
                // 落とした音源は曲 id で並べてある。別のサーバでは別の曲を指す。
                withContext(Dispatchers.IO) { cache.clear() }
            }

            val remaining = withContext(Dispatchers.IO) { cache.sizeBytes() }
            _uiState.update {
                it.copy(
                    serverBaseUrl = settings.serverBaseUrl,
                    serverUrlDraft = settings.serverBaseUrl,
                    serverUrlStatus = ServerUrlStatus.Editing,
                    cacheUsedBytes = remaining,
                )
            }
        }
    }

    /**
     * ライブラリを取り込み直す（docs/adr/0061）。
     *
     * **起動時にしか同期しない**ので、開いたままではサーバの再スキャンを取り込めない。
     * ここが唯一の手動の口になる。
     *
     * 中身は Android 版と同じ [SyncLibraryUseCase]。**差分か全件かは実装側の既定のまま**で、
     * Windows は毎回全件（メモリ保持でカーソルを持たない。決定3）。
     *
     * 一覧は `InMemoryLibrary` の `StateFlow` を購読しているので、
     * **取り込めば画面は勝手に追随する。** ここで画面へ通知する必要はない。
     */
    fun syncLibrary() {
        if (_uiState.value.syncStatus == LibrarySyncStatus.Running) return

        _uiState.update { it.copy(syncStatus = LibrarySyncStatus.Running) }
        scope.launch {
            val status = when (val result = syncLibrary.invoke()) {
                is AppResult.Success -> LibrarySyncStatus.Done(library.observeAllTracks().first().size)
                is AppResult.Failure -> LibrarySyncStatus.Failed(AppErrorText.of(result.error))
            }
            _uiState.update { it.copy(syncStatus = status) }
        }
    }

    /**
     * ログアウト（docs/adr/0056 決定4）。
     *
     * 落とした音源は**消さない。** 同じ接続先へ入り直すなら、そのまま使える。
     */
    fun signOut() {
        scope.launch { sessionEnder.endSession() }
    }

    /**
     * 上限を変える。
     *
     * **その場で整理まで行う。** 下げたのに減らないと、効いたのかどうかが分からない。
     * [AudioCache] は上限を呼ぶたびに読み直すので、次の再生からではなく即座に効く。
     */
    /**
     * 記録の組を切り替える（docs/adr/0082 決定5）。
     *
     * **押したら即座に効く。** 再起動を求めない。
     * 不具合が出ている最中に切り替えたいので、次の起動からでは遅い。
     *
     * 保存するのは `settings`、効かせるのは [Log]。
     * **2つを同じ場所で呼ぶ**（接続先や出所と同じ形。docs/adr/0056 決定2）。
     */
    fun selectLogDetail(detail: LogDetail) {
        if (detail == settings.logDetail) return

        settings.setLogDetail(detail)
        Log.decide(detail)
        Log.info("LOG [level=${detail.label}]")
        _uiState.update { it.copy(logDetail = detail) }
    }

    /**
     * 記録の置き場を開く（docs/adr/0082 決定7）。
     *
     * `%LOCALAPPDATA%` は普通に辿れない場所にあるので、
     * **文書で「ここにあります」と書いても渡してもらえない。**
     */
    fun openLogDirectory() {
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching { logDirectory.createDirectories() }
                    .mapCatching { Desktop.getDesktop().open(logDirectory.toFile()) }
                    .onFailure { Log.warn("LOG [置き場を開けなかった: $logDirectory]", it) }
            }
        }
    }

    fun selectCacheLimit(bytes: Long) {
        if (bytes == _uiState.value.cacheLimitBytes) return

        settings.setAudioCacheLimitBytes(bytes)
        _uiState.update { it.copy(cacheLimitBytes = settings.audioCacheLimitBytes, isMeasuring = true) }

        scope.launch {
            val used = withContext(Dispatchers.IO) { cache.trim().sizeBytes }
            _uiState.update { it.copy(cacheUsedBytes = used, isMeasuring = false) }
        }
    }

    /**
     * 出所を切り替える（docs/adr/0070 決定5）。
     *
     * **ここは呼ぶだけ。** 再生の停止・曲目の破棄・画面の切り替えは
     * [SourceSwitcher] の実装（`RootPresenter`）が受け持つ。
     * 設定の面が画面の行き先を決めると、経路ごとに行き先が増える。
     */
    fun switchSource(source: LibrarySource) {
        if (source == settings.librarySource) return
        sourceSwitcher.switchSource(source)
    }

    /**
     * 音源の置き場だけを変える（出所はオフラインのまま）。
     *
     * **出所を変えるのと同じ経路を通す。** 置き場が変われば
     * 相対パスが変わり、**id が全部変わる**（docs/adr/0070 決定3）。
     * 取り込み直しと再生停止が要る点はまったく同じ。
     */
    fun changeOfflineRoot(root: String) {
        if (root.isBlank()) return
        sourceSwitcher.switchSource(LibrarySource.Offline(root))
    }
}
