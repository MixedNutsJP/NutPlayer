package com.mixednuts.nutplayer.desktop.ui.settings

import com.mixednuts.nutplayer.desktop.data.EditableSettings
import com.mixednuts.nutplayer.desktop.stream.AudioCache
import com.mixednuts.nutplayer.desktop.ui.root.SessionEnder
import com.mixednuts.nutplayer.domain.network.ServerUrlCheck
import com.mixednuts.nutplayer.domain.network.ServerUrlInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    private val scope: CoroutineScope,
) {
    private val _uiState = MutableStateFlow(
        SettingsUiState.initial(
            serverBaseUrl = settings.serverBaseUrl,
            cacheLimitBytes = settings.audioCacheLimitBytes,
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
    fun selectCacheLimit(bytes: Long) {
        if (bytes == _uiState.value.cacheLimitBytes) return

        settings.setAudioCacheLimitBytes(bytes)
        _uiState.update { it.copy(cacheLimitBytes = settings.audioCacheLimitBytes, isMeasuring = true) }

        scope.launch {
            val used = withContext(Dispatchers.IO) { cache.trim().sizeBytes }
            _uiState.update { it.copy(cacheUsedBytes = used, isMeasuring = false) }
        }
    }
}
