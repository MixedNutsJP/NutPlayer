package com.mixednuts.nutplayer.desktop.ui.login

import com.mixednuts.nutplayer.domain.auth.Credentials
import com.mixednuts.nutplayer.domain.repository.AuthRepository
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * ログイン画面の状態（docs/adr/0042）。
 *
 * **接続先の入力も兼ねる。** Android 版は接続先設定とログインを別画面にしているが、
 * あちらは招待リンクから接続先が降ってくる経路がある（docs/adr/0028）。
 * デスクトップにその経路は無く、**初回に必ず両方を聞く**ことになるので1画面にまとめる。
 */
class LoginPresenter(
    private val auth: AuthRepository,
    private val saveServerUrl: (String) -> Unit,
    private val scope: CoroutineScope,
    private val onSignedIn: () -> Unit,
) {
    private val _state = MutableStateFlow<LoginUiState>(LoginUiState.Idle)
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    fun signIn(serverUrl: String, username: String, password: String) {
        if (serverUrl.isBlank() || username.isBlank() || password.isBlank()) {
            _state.value = LoginUiState.Failed(AppError.Unexpected("すべて入力してください"))
            return
        }

        // 接続先は**ログインの成否に関わらず先に保存する。**
        // 打ち直しを毎回させない。焼き込まない方針（docs/adr/0022）とは別の話。
        saveServerUrl(serverUrl)

        _state.value = LoginUiState.InProgress
        scope.launch {
            val credentials = Credentials(username = username, password = password)
            when (val result = auth.logIn(credentials, deviceName = DEVICE_NAME)) {
                is AppResult.Success -> {
                    _state.value = LoginUiState.Idle
                    onSignedIn()
                }

                is AppResult.Failure -> _state.value = LoginUiState.Failed(result.error)
            }
        }
    }

    private companion object {
        /** サーバの会員画面に出る名前。どこから繋いだかが分かるようにする。 */
        const val DEVICE_NAME = "NutPlayer for Windows"
    }
}

sealed interface LoginUiState {

    data object Idle : LoginUiState

    data object InProgress : LoginUiState

    data class Failed(val error: AppError) : LoginUiState
}
