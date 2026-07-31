package com.mixednuts.nutplayer.ui.screen.root

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.repository.SettingsRepository
import com.mixednuts.nutplayer.domain.usecase.ObserveSessionUseCase
import com.mixednuts.nutplayer.domain.usecase.RestoreSessionUseCase
import com.mixednuts.nutplayer.ui.navigation.Destination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface RootUiState {
    data object Deciding : RootUiState
    data class Routed(val start: Destination) : RootUiState
}

/**
 * 起動時の入口振り分け。
 *
 * セッション判定をここに集約し、**各画面では行わない**。
 * 判定が分散すると「ログイン前なのにライブラリが見える」経路が生まれる。
 */
@HiltViewModel
class RootViewModel @Inject constructor(
    private val restoreSession: RestoreSessionUseCase,
    private val settingsRepository: SettingsRepository,
    observeSession: ObserveSessionUseCase,
) : ViewModel() {

    private val uiState = MutableStateFlow<RootUiState>(RootUiState.Deciding)
    val state: StateFlow<RootUiState> = uiState.asStateFlow()

    /** セッション喪失（リフレッシュ失敗）を UI が拾ってログイン画面へ戻すために公開する。 */
    val session: StateFlow<Session> = observeSession()
        .stateIn(viewModelScope, SharingStarted.Eagerly, Session.Unauthenticated)

    init {
        viewModelScope.launch { decide() }
    }

    private suspend fun decide() {
        if (!settingsRepository.observeSettings().first().isServerConfigured) {
            uiState.value = RootUiState.Routed(Destination.ServerSetup)
            return
        }

        restoreSession()

        // 復元の成否ではなく、終わった後の状態で決める。
        // 通信不能でもトークンが残っていればライブラリへ入れる（キャッシュを見せる）。
        val hasStoredToken = settingsRepository.observeSettings().first().hasAuthToken
        uiState.value = when {
            session.value is Session.Authenticated -> RootUiState.Routed(Destination.Library)
            hasStoredToken -> RootUiState.Routed(Destination.Library)
            else -> RootUiState.Routed(Destination.Login)
        }
    }
}
