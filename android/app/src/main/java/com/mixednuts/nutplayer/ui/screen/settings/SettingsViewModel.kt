package com.mixednuts.nutplayer.ui.screen.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.repository.AppSettings
import com.mixednuts.nutplayer.domain.repository.SettingsRepository
import com.mixednuts.nutplayer.domain.usecase.LogOutUseCase
import com.mixednuts.nutplayer.domain.usecase.ObserveSessionUseCase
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
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    observeSession: ObserveSessionUseCase,
    settingsRepository: SettingsRepository,
    private val logOut: LogOutUseCase,
) : ViewModel() {

    val state: StateFlow<SettingsUiState?> =
        combine(observeSession(), settingsRepository.observeSettings()) { session, settings ->
            SettingsUiState(session, settings)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    private val loggedOutState = MutableStateFlow(false)
    val loggedOut: StateFlow<Boolean> = loggedOutState.asStateFlow()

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
