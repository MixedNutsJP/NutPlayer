package com.mixednuts.nutplayer.ui.screen.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.repository.AppSettings
import com.mixednuts.nutplayer.domain.repository.AudioEffectRepository
import com.mixednuts.nutplayer.data.preference.SettingsDataStore
import com.mixednuts.nutplayer.domain.library.LibrarySource
import com.mixednuts.nutplayer.domain.repository.SettingsRepository
import com.mixednuts.nutplayer.domain.usecase.LogOutUseCase
import com.mixednuts.nutplayer.domain.usecase.ObserveSessionUseCase
import com.mixednuts.nutplayer.ui.screen.effect.EffectPresets
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val session: Session,
    val settings: AppSettings,
    /** 現在のエフェクト設定の要約。一覧から状態が読めるようにする。 */
    val effectSummary: String,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    observeSession: ObserveSessionUseCase,
    private val settingsRepository: SettingsRepository,
    /** ライブラリの出所（docs/adr/0076 決定7）。 */
    settings: SettingsDataStore,
    audioEffectRepository: AudioEffectRepository,
    private val logOut: LogOutUseCase,
) : ViewModel() {

    val state: StateFlow<SettingsUiState?> =
        combine(
            observeSession(),
            settingsRepository.observeSettings(),
            audioEffectRepository.observeSettings(),
        ) { session, settings, effect ->
            SettingsUiState(session, settings, EffectPresets.labelFor(effect))
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    private val loggedOutState = MutableStateFlow(false)
    val loggedOut: StateFlow<Boolean> = loggedOutState.asStateFlow()

    /**
     * いまの出所。**未選択なら null**（docs/adr/0070 決定5）。
     *
     * 設定の一番上に出し、押せば選択画面へ戻る。
     */
    val librarySource: StateFlow<LibrarySource?> = settings.observeLibrarySource()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /**
     * 音質は接続種別ごとに持つ（docs/adr/0025）。
     * 変更は次にキューを組んだときから効く。再生中の曲は切り替わらない。
     */
    fun onUnmeteredQualitySelected(quality: StreamQuality) {
        viewModelScope.launch { settingsRepository.updateStreamQualityOnUnmetered(quality) }
    }

    fun onMeteredQualitySelected(quality: StreamQuality) {
        viewModelScope.launch { settingsRepository.updateStreamQualityOnMetered(quality) }
    }

    /**
     * 上限は次回起動から効く。`SimpleCache` は生成時に受け取った値を変えられない
     * （docs/adr/0030）。
     */
    fun onCacheLimitSelected(bytes: Long) {
        viewModelScope.launch { settingsRepository.updateAudioCacheLimitBytes(bytes) }
    }

    fun onLogOut() {
        viewModelScope.launch {
            // 再生停止とキャッシュ削除も UseCase 側で行う。
            logOut()
            loggedOutState.value = true
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
