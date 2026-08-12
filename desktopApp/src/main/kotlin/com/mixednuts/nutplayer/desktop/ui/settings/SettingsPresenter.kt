package com.mixednuts.nutplayer.desktop.ui.settings

import com.mixednuts.nutplayer.desktop.data.AudioCacheSettings
import com.mixednuts.nutplayer.desktop.stream.AudioCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 設定画面の状態を持つ（docs/adr/0046）。
 *
 * **`ViewModel` と名乗らない**（[LibraryPresenter][com.mixednuts.nutplayer.desktop.ui.library.LibraryPresenter]
 * と同じ理由）。
 *
 * 置き場の大きさを数えるのはディスクを舐める仕事なので、**画面のスレッドで回さない。**
 */
class SettingsPresenter(
    private val settings: AudioCacheSettings,
    private val cache: AudioCache,
    private val scope: CoroutineScope,
) {
    private val _uiState = MutableStateFlow(
        SettingsUiState.initial(
            serverBaseUrl = settings.serverBaseUrl,
            cacheLimitBytes = settings.audioCacheLimitBytes,
        ),
    )

    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    /** 画面を開いたときに呼ぶ。数え直すだけで、何も変えない。 */
    fun refresh() {
        _uiState.update { it.copy(isMeasuring = true) }
        scope.launch {
            val used = withContext(Dispatchers.IO) { cache.sizeBytes() }
            _uiState.update {
                it.copy(
                    serverBaseUrl = settings.serverBaseUrl,
                    cacheLimitBytes = settings.audioCacheLimitBytes,
                    cacheUsedBytes = used,
                    isMeasuring = false,
                )
            }
        }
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
